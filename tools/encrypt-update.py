#!/usr/bin/env python3
"""Encrypts a CalTrack APK for the public update feed.

  UPDATE_KEY_FILE=path/to/update-key.txt tools/encrypt-update.py IN.apk OUT.ctu com.raiyan.caltrack.raiyan
  (or CALTRACK_UPDATE_KEY=<base64 key>)

Format: b"CTU1" + 12-byte random IV + AES-256-GCM(ciphertext + 16-byte tag),
AAD = b"caltrack-update-v1|" + package name, so a file can't be swapped between the two apps.
Prints a JSON line with the sha256 of the .ctu, the sha256 of the APK and the .ctu size. Never prints the key.
"""
import base64, hashlib, json, os, sys
from cryptography.hazmat.primitives.ciphers.aead import AESGCM


def key():
    f = os.environ.get("UPDATE_KEY_FILE")
    raw = open(f).read() if f else os.environ.get("CALTRACK_UPDATE_KEY", "")
    k = base64.b64decode("".join(raw.split()))
    if len(k) != 32:
        sys.exit("update key must be 32 bytes, base64")
    return k


def main():
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    src, dst, pkg = sys.argv[1:]
    plain = open(src, "rb").read()
    iv = os.urandom(12)
    ct = AESGCM(key()).encrypt(iv, plain, b"caltrack-update-v1|" + pkg.encode())
    out = b"CTU1" + iv + ct
    open(dst, "wb").write(out)
    print(json.dumps({"sha256": hashlib.sha256(out).hexdigest(), "apkSha256": hashlib.sha256(plain).hexdigest(), "size": len(out)}))


if __name__ == "__main__":
    main()
