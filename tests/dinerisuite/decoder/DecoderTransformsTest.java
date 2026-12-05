package dinerisuite.decoder;

import dinerisuite.core.Bytes;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import java.util.Arrays;

/**
 * Tests the decoder transforms added for wider coverage: gzip/deflate round
 * trips, gzip recognition by smart-decode, and the expanded set of named HTML
 * entities. Assertions use byte values so the source stays ASCII-only.
 */
public final class DecoderTransformsTest {

    private static byte[] dec(String name, String in) {
        try { return Transforms.decode(name, Bytes.bytes(in)); } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static byte[] dec(String name, byte[] in) {
        try { return Transforms.decode(name, in); } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static byte[] enc(String name, byte[] in) {
        try { return Transforms.encode(name, in); } catch (Exception e) { throw new RuntimeException(e); }
    }

    public void run() {
        Harness.suite("decoder transforms");

        Harness.test("gzip and deflate round-trip", () -> {
            byte[] data = Bytes.bytes("hello hello hello world world");
            Expect.isTrue(Arrays.equals(data, dec("gzip", enc("gzip", data))), "gzip");
            Expect.isTrue(Arrays.equals(data, dec("deflate", enc("deflate", data))), "deflate");
        });

        Harness.test("smart-decode recognises gzip by its magic number", () -> {
            byte[] gz = enc("gzip", Bytes.bytes("some compressible text text text"));
            Expect.equal(Transforms.guess(gz), " gzip", "guess gzip");
        });

        Harness.test("expanded named HTML entities decode to their code points", () -> {
            byte[] copy = dec("html", "&copy;");
            Expect.equal(copy.length, 1, "copyright is one Latin-1 byte");
            Expect.equal(copy[0] & 0xff, 169, "copyright code point");
            byte[] guil = dec("html", "&laquo;x&raquo;");
            Expect.equal(guil.length, 3, "two guillemets around x");
            Expect.equal(guil[0] & 0xff, 171, "laquo");
            Expect.equal(guil[2] & 0xff, 187, "raquo");
            Expect.isTrue(dec("html", "&euro;").length > 0, "euro decodes to something");
        });

        Harness.test("brotli round-trips every small size and alphabet", () -> {
            for (int size = 0; size <= 300; size++) {
                for (int symbols : new int[] { 1, 2, 3, 4, 5, 17, 256 }) {
                    byte[] data = new byte[size];
                    for (int i = 0; i < size; i++) data[i] = (byte) (i * 7 % symbols);
                    Expect.isTrue(Arrays.equals(data, dec("brotli", enc("brotli", data))), size + " bytes of " + symbols);
                }
            }
        });

        Harness.test("brotli round-trips random, skewed and repetitive data across blocks", () -> {
            java.util.Random random = new java.util.Random(7);
            for (int size : new int[] { 1000, 65535, 65536, 65537, 262143, 262144, 262145, 700000 }) {
                byte[] noise = new byte[size], skewed = new byte[size], repeated = new byte[size];
                random.nextBytes(noise);
                for (int i = 0; i < size; i++) {
                    skewed[i] = (byte) Math.min(255, (int) (-Math.log(random.nextDouble()) * 9));
                    repeated[i] = (byte) "a repeated line of text, ".charAt(i % 25);
                }
                for (byte[] data : new byte[][] { noise, skewed, repeated }) {
                    Expect.isTrue(Arrays.equals(data, dec("brotli", enc("brotli", data))), "size " + size);
                }
                Expect.isTrue(enc("brotli", noise).length < size + size / 50 + 400, "noise grows very little at " + size);
                Expect.isTrue(enc("brotli", repeated).length < 400, "repeats shrink at " + size);
            }
        });

        Harness.test("brotli finds repeats far back in the data", () -> {
            byte[] far = new byte[900000];
            java.util.Random random = new java.util.Random(11);
            random.nextBytes(far);
            System.arraycopy(far, 0, far, 600000, 250000);
            byte[] packed = enc("brotli", far);
            Expect.isTrue(Arrays.equals(far, dec("brotli", packed)), "round trip");
            Expect.isTrue(packed.length < 680000, "the repeat is not stored twice: " + packed.length);
        });
    }
}
