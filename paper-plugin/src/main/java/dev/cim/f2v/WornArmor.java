package dev.cim.f2v;

/** BaseArmorItem texture families in Create 6.0.10. Goggles and backtanks use custom renderers. */
public final class WornArmor {
    private WornArmor() {}

    public static String asset(String item) {
        return switch (item) {
            case "create:cardboard_helmet", "create:cardboard_chestplate",
                 "create:cardboard_leggings", "create:cardboard_boots" -> "create:cardboard";
            case "create:copper_diving_helmet", "create:copper_diving_boots" -> "create:copper_diving";
            case "create:netherite_diving_helmet", "create:netherite_diving_boots" -> "create:netherite_diving";
            default -> null;
        };
    }
}
