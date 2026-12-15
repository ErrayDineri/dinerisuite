# Wordlists

Kept out of git: they are large, and anyone can download them again. To rebuild this folder on a new machine, get each list from its usual source and check that the checksum matches the copy that was here.

| File | Use | Usual source | sha256 |
|---|---|---|---|
| `rockyou.txt` | Classic password list (hashcat, john, stegseek, zip cracking) | SecLists, `Passwords/Leaked-Databases/rockyou.txt.tar.gz` (unpack it) | `6dfa76aa0e02303994fd1062d0ac983f0b69ece5474d85a5bba36362e19c1076` |
| `jwt.secrets.list` | Common JWT HMAC secrets (`hashcat -m 16500`) | wallarm/jwt-secrets, `jwt.secrets.list` | `d9aaae732134c7603189e7f4745ab806efaa12863c9da1c6523fe7d1424306c0` |

Check a download with `sha256sum -c` against these values. A newer upstream copy may differ; that's fine if you got it from the source above.
