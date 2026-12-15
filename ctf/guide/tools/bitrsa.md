# BitRSA

A collection of RSA attacks with an interactive menu: you give the parameters, it shows which attacks apply and runs the ones you choose. Good for the multi-key attacks, where it asks for several n, e, c.

## The attacks

- **One key:** small e, Wiener (small d), chosen ciphertext, factorisation, Fermat (p and q close together).
- **Several keys:** common modulus (same n, two e), common factor (two n share a prime), Håstad's broadcast (same m, e keys), related messages (Franklin–Reiter), Coppersmith (stereotyped messages).
- **Keys:** extract n and e from a public PEM, or everything from a private PEM.

## Using it here

It runs **interactive**: start it without a parameters file and type into the input line under the console as it asks for `n`, `e`, `c` (several values separated as it says), extra arguments, then the attack number.

To skip the questions, write a parameters file and give it in *Parameters (JSON)*:

```json
{
  "data": { "n": [123, 456], "e": [3, 3], "c": [789, 1011] },
  "prefix": "flag{",
  "len_flag": 32,
  "timeout": 60
}
```

`prefix` and `len_flag` help the attacks that recover a partially known message (Coppersmith).

*Public key (PEM)* / *Private key (PEM)* just print the numbers inside a key file.

## Tips

- It runs in `envs/sage`, since Wiener, common modulus and Coppersmith use Sage.
- For a single key whose weakness you don't know, RsaCtfTool tries more attacks automatically; BitRSA shines when you know which multi-key attack you need.
