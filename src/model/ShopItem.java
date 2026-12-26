package model;

/** Enum names are stable storage keys. Display names are translated by the view. */
public enum ShopItem {
    EARS("Cheetah Ears", 25), HAT("Savanna Hat", 40), STARS("Star Trail", 60),
    CAPE("Night Cape", 80), ARMOUR("Silver Armor", 110), CROWN("Golden Crown", 150);

    public final String label;
    public final int price;

    ShopItem(String label, int price) {
        this.label = label;
        this.price = price;
    }
}
