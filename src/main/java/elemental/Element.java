package elemental;

public enum Element {
    VOID("Void Scythe", "void_scythe", 0xA020F0, 0x202020, 3),
    FLAME("Blazing Piercer", "blazing_katana", 0xFFE000, 0xFF7000, 4),
    ICE("Frost Fang", "frost_fang", 0xBFF4FF, 0x3A8DFF, 3),
    LIGHT("Dawn Blade", "dawn_blade", 0xFFFFFF, 0xFFD866, 3);

    public final String weapon, model;
    public final int color, color2, maxLevel;

    Element(String weapon, String model, int color, int color2, int maxLevel) {
        this.weapon = weapon; this.model = model; this.color = color; this.color2 = color2; this.maxLevel = maxLevel;
    }
}
