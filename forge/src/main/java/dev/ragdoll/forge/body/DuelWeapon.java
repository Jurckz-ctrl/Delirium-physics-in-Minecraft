package dev.ragdoll.forge.body;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

import static dev.ragdoll.forge.body.BladeMotion.*;

/** Length from the primary grip to the striking end in adult rig units. */
public enum DuelWeapon {
    NONE(0,false), SWORD(1.12,false), AXE(.92,false), TRIDENT(1.47,true),
    PIKE(1.88,true), LANCE(1.82,true), GLAIVE(1.52,true), GREAT_AXE(1.25,true);

    public final double length;
    public final boolean longGrip;

    DuelWeapon(double length,boolean longGrip) {
        this.length=length;
        this.longGrip=longGrip;
    }

    public static DuelWeapon of(Item item) {
        // Optional mod. Pike and glaive both inherit SwordItem, while LanceItem is a plain Item.
        return switch (item.getClass().getName()) {
            case "ydmsama.hundred_years_war.main.item.PikeItem" -> PIKE;
            case "ydmsama.hundred_years_war.main.item.LanceItem" -> LANCE;
            case "ydmsama.hundred_years_war.main.item.LongHandledBladeItem" -> GLAIVE;
            case "ydmsama.hundred_years_war.main.item.BeastlordGreataxeItem" -> GREAT_AXE;
            default -> item instanceof TridentItem ? TRIDENT : item instanceof AxeItem ? AXE
                    : item instanceof SwordItem ? SWORD : NONE;
        };
    }

    BladeMotion attack(float roll,boolean counter) {
        return switch (this) {
            case NONE -> STOP;
            case AXE, GREAT_AXE -> CHOP;
            case PIKE, LANCE, TRIDENT -> SPEAR;
            case GLAIVE -> counter || roll<.7f ? SLASH : SWING;
            case SWORD -> counter ? RIPOSTE : roll<.45f ? SLASH : SWING;
        };
    }
}
