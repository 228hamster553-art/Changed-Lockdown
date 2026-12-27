package lockdown;

enum AccessZone {
    WAREHOUSE("warehouse", "Склады"),
    LABORATORY("laboratory", "Лаборатории"),
    SAMPLES("samples", "Склад образцов"),
    HOUSING("housing", "Жилой модуль"),
    FLOODED("flooded", "Затопленные коридоры"),
    DEEP("deep", "Глубокие лаборатории"),
    DARK("dark", "Тёмные лаборатории"),
    SERVICE("service", "Служебные коридоры");

    final String id;
    final String label;

    AccessZone(String id, String label) {
        this.id = id;
        this.label = label;
    }

    static AccessZone byId(String id) {
        for (AccessZone zone : values()) if (zone.id.equals(id)) return zone;
        return null;
    }
}
