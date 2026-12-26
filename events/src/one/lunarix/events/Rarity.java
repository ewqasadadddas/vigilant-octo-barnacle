package one.lunarix.events;

/** How good the loot is. weight is the chance to be chosen among the others, 0 never. */
record Rarity(String id, String name, String stars, int weight) {
    String label() {
        return name + " " + stars;
    }
}
