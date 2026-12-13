package dev.cim.f2v;

/** Create armor texture families. Backtanks use the source torso layer; the tank mesh itself is not an armor layer. */
public final class WornArmor {
    private WornArmor() {}

    public static String asset(String item) {
        return switch (item) {
            case "create:cardboard_helmet", "create:cardboard_chestplate",
                 "create:cardboard_leggings", "create:cardboard_boots" -> "create:cardboard";
            case "create:copper_diving_helmet", "create:copper_diving_boots", "create:copper_backtank" -> "create:copper_diving";
            case "create:netherite_diving_helmet", "create:netherite_diving_boots", "create:netherite_backtank" -> "create:netherite_diving";
            default -> null;
        };
    }
}
