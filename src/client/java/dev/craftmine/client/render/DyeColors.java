package dev.craftmine.client.render;

import net.minecraft.world.item.DyeColor;

/**
 * 26.4 removed {@code DyeColor.getTextureDiffuseColor()} (dye colors became
 * fully data-driven textures). The snapshot port still needs plain ARGB
 * values for the travelling-mine beam tint and the /room grid UI, so this
 * table carries the classic per-dye colors that vanilla used to sample.
 */
public final class DyeColors {
    private static final int[] ARGB = new int[] {
        0xF9FFFE, // WHITE
        0xF9801D, // ORANGE
        0xC74EBD, // MAGENTA
        0x3AB3DA, // LIGHT_BLUE
        0xFED83D, // YELLOW
        0x80C71F, // LIME
        0xF38BAA, // PINK
        0x474F52, // GRAY
        0x9D9D97, // LIGHT_GRAY
        0x169C9C, // CYAN
        0x8932B8, // PURPLE
        0x3C44AA, // BLUE
        0x835432, // BROWN
        0x5E7C16, // GREEN
        0xB02E26, // RED
        0x1D1D21  // BLACK
    };

    private DyeColors() {
    }

    public static int rgb(DyeColor color) {
        return ARGB[color.getId() % ARGB.length];
    }
}
