package me.intertwine;

import org.bukkit.Material;

public enum Weapon {
    FROZENDEATH("FrozenDeath", Material.NETHERITE_AXE, 0x8FE3FF, "Freezing Touch", "Frozen Ground", "Absolute Zero"),
    BLOODREAVER("Bloodreaver", Material.NETHERITE_SWORD, 0xB0001E, "Bloodlust", "Blood Chain", "Crimson Execution"),
    STARFALL("Starfall", Material.NETHERITE_SPEAR, 0xFFE066, "Starlight", "Meteor Shot", "Starfall"),
    SOULRENDER("Soulrender", Material.NETHERITE_SWORD, 0x45D9D0, "Soul Collector", "Soul Release", "Soul Collapse"),
    TEMPEST("Tempest", Material.MACE, 0x5B8CFF, "Static", "Thunderclap", "Storm Surge"),
    PHANTOMS_GRASP("Phantom's Grasp", Material.NETHERITE_SWORD, 0x9B7BD4, "Haunting", "Phantom Pull", "Eternal Prison"),
    SUNBREAKER("Sunbreaker", Material.NETHERITE_SWORD, 0xFF8C1A, "Solar Heat", "Solar Burst", "Dying Sun"),
    GRAVEKEEPER("Gravekeeper", Material.NETHERITE_SWORD, 0x6B8F4E, "Deathmark", "Grave Rise", "Final Burial"),
    LEVIATHAN("Leviathan", Material.TRIDENT, 0x1666A8, "Deep Pressure", "Tidal Crash", "Abyssal Maw"),
    BLACKOUT("Blackout", Material.CROSSBOW, 0x4B3A63, "Blindspot", "Void Bolt", "Total Eclipse"),
    WORLDSPLITTER("Worldsplitter", Material.MACE, 0xD93BD9, "Fracture", "Groundbreaker", "World End"),
    SERAPHIM("Seraphim", Material.BOW, 0xFFF4B8, "Blessing", "Divine Arrow", "Heaven's Judgment"),
    DOOMBRINGER("Doombringer", Material.NETHERITE_AXE, 0xE03C31, "Rage", "Executioner's Swing", "Last Stand"),
    FATEWEAVER("Fateweaver", Material.CLOCK, 0xE8C170, "Second Chance", "Rewind", "Frozen Moment");

    public final String title, passive, ability, ultimate;
    public final Material material;
    public final int color;

    Weapon(String title, Material material, int color, String passive, String ability, String ultimate) {
        this.title = title; this.material = material; this.color = color;
        this.passive = passive; this.ability = ability; this.ultimate = ultimate;
    }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
}
