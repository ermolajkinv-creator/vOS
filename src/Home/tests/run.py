from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

home = Path(__file__).resolve().parents[1]
cases = ["HomeOrder", "IconStyle", "WidgetModel"]
with TemporaryDirectory(dir=home / "tests") as out:
    sources = [f"java/org/vos/home/{name}.java" for name in cases]
    tests = [f"tests/{name}Test.java" for name in cases]
    run(["javac", "-d", out, *sources, *tests], cwd=home, check=True)
    for name in cases:
        run(["java", "-cp", out, f"org.vos.home.{name}Test"], check=True)
