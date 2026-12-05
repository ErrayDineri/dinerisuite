package dinerisuite.engine;

import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Which of the engine's add-ons are kept between runs. Runs against a throwaway home directory. */
public final class AddonStoreTest {
    public void run() {
        Harness.suite("add-on store");

        Harness.test("an installed add-on is kept in place of its other versions, and can be removed", () -> {
            String home = System.getProperty("user.home");
            try {
                Path tmp = Files.createTempDirectory("dinerisuite-addons"), work = Files.createDirectory(tmp.resolve("work"));
                System.setProperty("user.home", tmp.toString());
                try {
                    Expect.equal(ZapEngine.installedAddons(), Set.of(), "none at first");
                    Files.writeString(work.resolve("graphql-alpha-1.zap"), "1");
                    Files.writeString(work.resolve("ZapVersions.xml"), "x");
                    ZapEngine.keepAddons(work, ZapEngine.addonStore());
                    Files.delete(work.resolve("graphql-alpha-1.zap"));
                    Files.writeString(work.resolve("graphql-beta-2.zap"), "2");
                    Files.writeString(work.resolve("graphqlExtra-beta-1.zap"), "3");
                    ZapEngine.keepAddons(work, ZapEngine.addonStore());
                    try (var s = Files.list(ZapEngine.addonStore())) {
                        Expect.equal(s.map(p -> p.getFileName().toString()).sorted().toList(), List.of("graphql-beta-2.zap", "graphqlExtra-beta-1.zap"), "only add-ons, only the newest");
                    }
                    try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(Files.newOutputStream(ZapEngine.addonStore().resolve("jwt-alpha-1.0.3.zap")))) {
                        z.putNextEntry(new java.util.zip.ZipEntry("ZapAddOn.xml"));
                        z.write("<zapaddon><ascanrules><ascanrule>a.B</ascanrule></ascanrules><pscanrules><pscanrule>c</pscanrule><pscanrule>d</pscanrule></pscanrules></zapaddon>".getBytes());
                    }
                    Expect.equal(java.util.Arrays.toString(ZapEngine.addonChecks("jwt")), "[1, 2]", "the checks an add-on brings");
                    Expect.isNull(ZapEngine.addonChecks("none"), "nothing for one not installed");
                    Files.delete(ZapEngine.addonStore().resolve("jwt-alpha-1.0.3.zap"));
                    try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(Files.newOutputStream(ZapEngine.addonStore().resolve("jwt-alpha-1.0.3.zap")))) {
                        z.putNextEntry(new java.util.zip.ZipEntry("ZapAddOn.xml"));
                        z.write(("<?xml version=\"1.0\"?><zapaddon><name>JWT Support</name><version>1.0.3</version><status>alpha</status>"
                                + "<dependencies><addons><addon><id>commonlib</id></addon><addon><id>fuzz</id><version>13.*</version></addon></addons></dependencies>"
                                + "<extensions><extension v=\"1\"><classname>a.X</classname><dependencies><addons><addon><id>other</id></addon></addons></dependencies></extension></extensions>"
                                + "<ascanrules><ascanrule>a.B</ascanrule></ascanrules></zapaddon>").getBytes());
                    }
                    Files.writeString(ZapEngine.addonStore().resolve("broken-beta-2.0.zap"), "not a zip");
                    var details = ZapEngine.installedAddonDetails();
                    Expect.equal(details.stream().map(ZapEngine.Addon::name).toList(), List.of("broken", "graphql", "graphqlExtra", "JWT Support"), "by name");
                    var jwt = details.get(3);
                    Expect.equal(List.of(jwt.id(), jwt.version(), jwt.status()), List.of("jwt", "1.0.3", "alpha"), "as its description gives it");
                    Expect.equal(jwt.needs(), List.of("commonlib", "fuzz"), "the add-ons it needs, not those one of its parts may use");
                    Expect.equal(List.of(jwt.activeChecks(), jwt.passiveChecks()), List.of(1, 0), "its checks");
                    var broken = details.get(0);
                    Expect.equal(List.of(broken.version(), broken.status(), broken.needs().size()), List.of("2.0", "beta", 0), "an unreadable one, by its file name");
                    Files.delete(ZapEngine.addonStore().resolve("jwt-alpha-1.0.3.zap"));
                    Files.delete(ZapEngine.addonStore().resolve("broken-beta-2.0.zap"));
                    ZapEngine.removeAddon("graphql");
                    Expect.equal(ZapEngine.installedAddons(), Set.of("graphqlExtra"), "only the one asked for goes");
                } finally {
                    System.setProperty("user.home", home);
                    try (var all = Files.walk(tmp)) { all.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
                }
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        });
    }
}
