# Release signing key

`bscan-release-keystore.jks.enc.b64` is the release keystore, AES-256-CBC encrypted
(`openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -md sha256 -salt`), then base64 encoded.
Without the passphrase it is noise; it is safe in a public repo for that reason.

The keystore it decrypts to is PKCS12, alias `bscan`, RSA 2048, and its certificate
SHA-256 is `e6a064a50b93cd1c3bd9759ece3345138f66e441b1d12238d37d9b49dc1f3cd0`.
That fingerprint is the check: after decrypting, `keytool -list -v` must print exactly it,
or the blob is not the key this project has been releasing with.

Recovery, on any machine with the passphrase:

```
base64 -d signing/bscan-release-keystore.jks.enc.b64 > /tmp/release.jks.enc
openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -md sha256 \
  -in /tmp/release.jks.enc -out /tmp/release.jks -pass "file:/path/to/passphrase"
keytool -list -v -keystore /tmp/release.jks -storepass "<store password>" | grep SHA256
export BSCAN_KEYSTORE_PATH=/tmp/release.jks
export BSCAN_KEYSTORE_PASSWORD="<store password>"
export BSCAN_KEY_ALIAS=bscan
export BSCAN_KEY_PASSWORD="<store password>"   # PKCS12: the key password equals the store password
cd android && ./gradlew assembleRelease
```

The passphrase and the store password are in the vault, not here.
