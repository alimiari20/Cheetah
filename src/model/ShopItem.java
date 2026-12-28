package model;

/** Enum names are stable storage keys. Display names are translated by the view. */
public enum ShopItem {
    EARS("Cheetah Adventurer", 25), HAT("Cheetah Scout", 40), STARS("Star Guardian", 60),
    CAPE("Night Knight", 80), ARMOUR("Crimson Shadow", 110), CROWN("Royal Star Knight", 150);

    public final String label;
    public final int price;

    ShopItem(String label, int price) {
        this.label = label;
        this.price = price;
    }
}
