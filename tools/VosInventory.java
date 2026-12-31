// Batch verifier for vos_inventory.py. Uses the same Android SDK library as apksigner.
import com.android.apksig.ApkVerifier;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class VosInventory {
    public static void main(String[] args) throws Exception {
        File apk = new File(args[0]);
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        while ("verify".equals(input.readLine())) {
            ApkVerifier.Result result = new ApkVerifier.Builder(apk).build().verify();
            if (!result.isVerified()) {
                throw new IllegalArgumentException("Invalid APK: " + result.getAllErrors());
            }
            var signers = result.getSignerCertificates();
            if (signers.size() != 1) {
                throw new IllegalArgumentException("Expected one APK signer, found " + signers.size());
            }
            byte[] fingerprint = sha256.digest(signers.get(0).getEncoded());
            System.out.println(HexFormat.of().formatHex(fingerprint));
        }
    }
}
