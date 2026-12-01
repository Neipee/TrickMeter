#!/usr/bin/env python3
"""Compile, test, sign and verify TrickMeter using the Android SDK and Java."""

import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parent
MAIN = ROOT / "app" / "src" / "main"
TEST = ROOT / "app" / "src" / "test" / "java"
IS_WINDOWS = os.name == "nt"
BUILD_TOOLS = "36.0.0"
APK_NAME = "TrickMeter-v1.0.0.apk"


def run(*args, env=None):
    subprocess.run([str(arg) for arg in args], cwd=ROOT, env=env, check=True)


def java_tool(name):
    java = os.environ.get("JAVA_HOME")
    suffix = ".exe" if IS_WINDOWS else ""
    return Path(java) / "bin" / (name + suffix) if java else name


def compile_java(destination, sources, *flags):
    destination.mkdir()
    run(java_tool("javac"), "--release", "17", "-encoding", "UTF-8", "-d", destination,
        *flags, *sorted(sources))


def test(work):
    classes = work / "test"
    core = [path for path in (MAIN / "java").rglob("*.java") if path.name != "MainActivity.java"]
    compile_java(classes, [*core, *TEST.rglob("*.java")])
    run(java_tool("java"), "-cp", classes, "io.github.neipee.trickmeter.TraceTest")


def android_sdk():
    location = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if location:
        return Path(location)
    if IS_WINDOWS:
        return Path(os.environ["LOCALAPPDATA"]) / "Android" / "Sdk"
    if os.sys.platform == "darwin":
        return Path.home() / "Library" / "Android" / "sdk"
    return Path.home() / "Android" / "Sdk"


def signing_key(args):
    env = os.environ.copy()
    if args.keystore:
        if not env.get("TRICKMETER_KEY_PASSWORD"):
            raise SystemExit("Définissez TRICKMETER_KEY_PASSWORD pour le magasin de clés choisi.")
        return args.keystore.resolve(), args.alias, env

    key = Path.home() / ".android" / "trickmeter-local.p12"
    key.parent.mkdir(parents=True, exist_ok=True)
    env["TRICKMETER_KEY_PASSWORD"] = "android"
    if not key.exists():
        run(java_tool("keytool"), "-genkeypair", "-storetype", "PKCS12", "-keystore", key,
            "-storepass:env", "TRICKMETER_KEY_PASSWORD", "-alias", "local",
            "-keyalg", "RSA", "-keysize", 2048, "-validity", 10000,
            "-dname", "CN=TrickMeter Local Development", env=env)
    return key, "local", env


def build(work, args):
    sdk = android_sdk()
    tools = sdk / "build-tools" / BUILD_TOOLS
    jar = sdk / "platforms" / "android-36" / "android.jar"
    if not tools.is_dir() or not jar.is_file():
        raise SystemExit(f"Installez Android 36 et Build Tools {BUILD_TOOLS} dans {sdk}.")
    exe = ".exe" if IS_WINDOWS else ""
    aapt = tools / ("aapt2" + exe)
    resources = work / "resources.zip"
    bundle = work / "resources.apk"
    run(aapt, "compile", "--dir", MAIN / "res", "-o", resources)
    run(aapt, "link", "-o", bundle, "-I", jar, "--manifest", MAIN / "AndroidManifest.xml", resources)
    classes = work / "classes"
    compile_java(classes, (MAIN / "java").rglob("*.java"), "-classpath", jar)
    dex = work / "dex"
    dex.mkdir()
    run(java_tool("java"), "-cp", tools / "lib" / "d8.jar", "com.android.tools.r8.D8",
        "--release", "--min-api", "23", "--lib", jar, "--output", dex,
        *sorted(classes.rglob("*.class")))
    with zipfile.ZipFile(bundle, "a", compression=zipfile.ZIP_DEFLATED) as apk:
        for path in sorted(dex.glob("*.dex")):
            apk.write(path, path.name)

    aligned = work / "aligned.apk"
    zipalign = tools / ("zipalign" + exe)
    run(zipalign, "-f", "-P", "16", "4", bundle, aligned)
    sign = (java_tool("java"), "-jar", tools / "lib" / "apksigner.jar")
    key, alias, env = signing_key(args)
    signed = work / APK_NAME
    run(*sign, "sign", "--ks", key, "--ks-key-alias", alias,
        "--ks-pass", "env:TRICKMETER_KEY_PASSWORD", "--v4-signing-enabled", "false",
        "--out", signed, aligned, env=env)
    run(*sign, "verify", "--verbose", "--print-certs", signed)
    run(zipalign, "-c", "-P", "16", "4", signed)
    run(aapt, "dump", "badging", signed)
    output = ROOT / "dist" / APK_NAME
    output.parent.mkdir(exist_ok=True)
    shutil.copyfile(signed, output)
    print(output, flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tests-only", action="store_true")
    parser.add_argument("--keystore", type=Path)
    parser.add_argument("--alias", default="trickmeter")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="trickmeter-") as directory:
        work = Path(directory)
        test(work)
        if not args.tests_only:
            build(work, args)


if __name__ == "__main__":
    main()
