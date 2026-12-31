package lockdown.updater;

import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

public final class SignedRelease {
    public static final String CHANNEL = "https://github.com/228hamster553-art/Changed-Lockdown/releases/latest/download/lockdown-channel.txt";
    private static final String BASE = "https://github.com/228hamster553-art/Changed-Lockdown/releases/download/";
    private static final String PUBLIC_KEY = "MCowBQYDK2VwAyEA5RKHgm1KWzLnHHY4Lplg8xddow5lXnuj+SvZZEVs56M=";
    public record Build(String version, String protocol, String changed, String addon, String digest, long size, URI url) {}

    public static List<Build> verify(byte[] bytes) throws IOException, GeneralSecurityException {
        if (bytes.length > 65536) throw new IOException("Oversized channel");
        String raw = new String(bytes, java.nio.charset.StandardCharsets.US_ASCII);
        int prefix = raw.indexOf('\n');
        if (prefix < 0) throw new IOException("Missing signature");
        var key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY)));
        var signature = Signature.getInstance("Ed25519");
        signature.initVerify(key);
        signature.update(bytes, prefix + 1, bytes.length - prefix - 1);
        if (!signature.verify(Base64.getDecoder().decode(raw.substring(0, prefix)))) throw new IOException("Invalid signature");
        var builds = new java.util.ArrayList<Build>();
        for (String line : raw.substring(prefix + 1).split("\\n")) {
            String[] fields = line.split("\\|", -1);
            if (fields.length != 8 || !fields[0].matches("[0-9]+\\.[0-9]+\\.[0-9]+(-test)?")
                    || !fields[1].equals("1.20.1") || !fields[2].equals("47") || !fields[3].matches("[0-9]{1,10}")
                    || !fields[4].matches("[0-9.]{1,24}") || !fields[5].matches("[0-9.]{1,24}")
                    || !fields[6].matches("[0-9a-f]{64}")) throw new IOException("Invalid build metadata");
            long size = Long.parseLong(fields[7]);
            if (size <= 0 || size > 200_000_000L) throw new IOException("Invalid size");
            String version = fields[0];
            builds.add(new Build(version, fields[3], fields[4], fields[5], fields[6], size,
                    URI.create(BASE + "v" + version + "/lockdown-" + version + "-forge-1.20.1.jar")));
        }
        return List.copyOf(builds);
    }

    public static void verifyJar(Build build, Path jar) throws IOException, GeneralSecurityException {
        if (Files.size(jar) != build.size()) throw new IOException("Wrong JAR size");
        var hash = MessageDigest.getInstance("SHA-256");
        try (var in = new DigestInputStream(Files.newInputStream(jar), hash)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        if (!HexFormat.of().formatHex(hash.digest()).equals(build.digest())) throw new IOException("Wrong SHA-256");
        try (var file = new JarFile(jar.toFile())) {
            var entry = file.getJarEntry("META-INF/mods.toml");
            if (entry == null || entry.getSize() > 32768) throw new IOException("Missing Forge metadata");
            var metadata = new String(file.getInputStream(entry).readNBytes(32768), java.nio.charset.StandardCharsets.UTF_8);
            if (!metadata.contains("modId=\"lockdown\"") || !metadata.contains("version=\"" + build.version() + "\"")
                    || !metadata.contains("versionRange=\"[1.20.1,1.20.2)\"") || !metadata.contains("versionRange=\"[47,48)\""))
                throw new IOException("Incompatible Forge mod");
        }
    }

    private SignedRelease() {}
}
