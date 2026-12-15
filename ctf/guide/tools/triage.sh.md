# Triage

Your first look at any challenge file: type, size, hashes, the first bytes, flag-looking strings (with your flag format), interesting strings, metadata, embedded files, and for executables their imports and protections; for captures, their protocols. It never runs the file.

## Usage

```
triage.sh <file>...
FLAG_RE='ADV\{[^}]+\}' triage.sh <file>     # the event's flag format
```

In the Toolbox, give the files under **More arguments**. Without `FLAG_RE` it looks for a general `prefix{…}` pattern.

## Tips

- In Challenges, **Triage files** runs it over everything in the challenge's `files/`, with the flag format from Environments.
- It's a script in `ctf/tools/triage.sh`: extend it with checks you keep doing by hand.
