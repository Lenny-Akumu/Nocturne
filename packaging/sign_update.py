#!/usr/bin/env python3
"""Ed25519 signatures for in-app updates (see docs/UPDATE_SIGNING.md). Needs `pip install cryptography`.

  sign_update.py keygen                     new key pair: the secret for CI, the public key for the app
  sign_update.py check                      CI: is signing set up right? prints sign=true|false (and to $GITHUB_OUTPUT)
  sign_update.py sign <version> <file>...   writes <file>.sig for each file, key from $UPDATE_SIGNING_KEY

A .sig is one line, "<sha256 hex> <base64 signature>", the signature covering
"nocturne-update:<version>:<sha256 hex>". The app (UpdateSigning.kt) checks exactly that.
"""
import base64, hashlib, os, re, sys

KOTLIN = 'composeApp/src/commonMain/kotlin/app/nocturne/data/UpdateSigning.kt'


def load_key(text):
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
    from cryptography.hazmat.primitives.serialization import load_pem_private_key
    text = text.strip()
    if text.startswith('-----BEGIN'):
        key = load_pem_private_key(text.encode(), password=None)
        if not isinstance(key, Ed25519PrivateKey):
            sys.exit('UPDATE_SIGNING_KEY is not an Ed25519 key')
        return key
    seed = base64.b64decode(text)
    if len(seed) != 32:
        sys.exit('UPDATE_SIGNING_KEY must be base64 of a 32-byte Ed25519 seed')
    return Ed25519PrivateKey.from_private_bytes(seed)


def public_b64(key):
    from cryptography.hazmat.primitives.serialization import Encoding, PublicFormat
    return base64.b64encode(key.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)).decode()


def embedded_key():
    m = re.search(r'const val UPDATE_PUBLIC_KEY = "([^"]*)"', open(KOTLIN, encoding='utf-8').read())
    if not m:
        sys.exit(f'UPDATE_PUBLIC_KEY not found in {KOTLIN}')
    return m.group(1).strip()


def sha256(path):
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for b in iter(lambda: f.read(1 << 20), b''):
            h.update(b)
    return h.hexdigest()


def output(sign):
    print(f'sign={"true" if sign else "false"}')
    if os.environ.get('GITHUB_OUTPUT'):
        with open(os.environ['GITHUB_OUTPUT'], 'a') as f:
            f.write(f'sign={"true" if sign else "false"}\n')


cmd = sys.argv[1] if len(sys.argv) > 1 else ''
if cmd == 'keygen':
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
    from cryptography.hazmat.primitives.serialization import Encoding, PrivateFormat, NoEncryption
    key = Ed25519PrivateKey.generate()
    seed = key.private_bytes(Encoding.Raw, PrivateFormat.Raw, NoEncryption())
    print('UPDATE_SIGNING_KEY (GitHub secret, keep private):')
    print(base64.b64encode(seed).decode())
    print('UPDATE_PUBLIC_KEY (goes in UpdateSigning.kt):')
    print(public_b64(key))
elif cmd == 'check':
    secret, embedded = os.environ.get('UPDATE_SIGNING_KEY', '').strip(), embedded_key()
    if not secret:
        if embedded:
            print('::error::The app requires signed updates (UPDATE_PUBLIC_KEY is set) but the UPDATE_SIGNING_KEY secret is missing')
            sys.exit(1)
        print('::warning::UPDATE_SIGNING_KEY is not set: this release is not signed')
        output(False)
    else:
        actual = public_b64(load_key(secret))
        if embedded and actual != embedded:
            print('::error::UPDATE_SIGNING_KEY does not match UPDATE_PUBLIC_KEY in UpdateSigning.kt')
            sys.exit(1)
        if not embedded:
            print(f'::warning::Signing, but the app does not check yet: set UPDATE_PUBLIC_KEY = "{actual}"')
        output(True)
elif cmd == 'sign' and len(sys.argv) > 3:
    key = load_key(os.environ.get('UPDATE_SIGNING_KEY', ''))
    version = sys.argv[2]
    for path in sys.argv[3:]:
        digest = sha256(path)
        sig = key.sign(f'nocturne-update:{version}:{digest}'.encode())
        with open(path + '.sig', 'w', encoding='ascii', newline='\n') as f:
            f.write(f'{digest} {base64.b64encode(sig).decode()}\n')
        print('signed', os.path.basename(path), digest)
else:
    sys.exit(__doc__)
