from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

home = Path(__file__).resolve().parents[1]
with TemporaryDirectory(dir=home / "tests") as out:
    run(["javac", "-d", out, "java/org/vos/home/HomeOrder.java",
         "tests/HomeOrderTest.java"], cwd=home, check=True)
    run(["java", "-cp", out, "org.vos.home.HomeOrderTest"], check=True)
