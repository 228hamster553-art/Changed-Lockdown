package lockdown;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

final class ServerDirectory {
    record Entry(String address, String name, int online, int capacity, String mode, String status,
                 String version, String protocol, int watchRoom, String changed, String addon) {
        boolean compatible() { return HealthSync.VERSION.equals(protocol); }

        String dependencies() {
            var needed = new ArrayList<String>();
            if (changed != null && !changed.isBlank() && !changed.equals(DirectoryHttp.installed("changed")))
                needed.add("Changed " + changed);
            if (addon != null && !addon.isBlank() && !addon.equals(DirectoryHttp.installed("changed_addon")))
                needed.add("Changed Addon " + addon);
            return String.join(" · ", needed);
        }
    }

    private static volatile String discoveredUrl = "";
    static void setDiscoveredUrl(String url) { discoveredUrl = url; }

    static String url() {
        String explicit = configuredUrl();
        return explicit.isEmpty() ? discoveredUrl : explicit;
    }

    static String configuredUrl() {
        var path = DirectoryHttp.file("directory-url.txt");
        String url = System.getProperty("lockdown.directory", "");
        try { if (url.isBlank() && Files.exists(path)) url = Files.readString(path).strip(); } catch (IOException ignored) {}
        try {
            if (!url.isBlank()) DirectoryHttp.endpoint(url, "");
            return url;
        } catch (IllegalArgumentException ex) { return ""; }
    }

    static List<String> favorites() {
        try {
            var addresses = DirectoryHttp.JSON.fromJson(Files.readString(DirectoryHttp.file("servers.json")), String[].class);
            return Arrays.stream(addresses).filter(ServerDirectory::validAddress).distinct().limit(100).toList();
        } catch (Exception ex) { return List.of(); }
    }

    static void favorites(List<String> addresses) throws IOException {
        DirectoryHttp.save(DirectoryHttp.file("servers.json"), DirectoryHttp.JSON.toJson(addresses));
    }

    static boolean validAddress(String address) {
        return address != null && !address.isBlank() && address.length() <= 255 && ServerAddress.m_171867_(address);
    }

    private ServerDirectory() {}
}
