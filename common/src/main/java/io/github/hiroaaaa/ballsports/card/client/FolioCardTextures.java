package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * Lazily generated 96x144 procedural card textures for Spirit Folios (Phase 3A).
 * Registered once as dynamic Minecraft textures so both the 2D first-person UNO fan
 * and 3D tabletop / opposite-maid held fans render cohesive card backs and faces.
 */
final class FolioCardTextures {
    private static final int W = 96;
    private static final int H = 144;
    private static Identifier backId;
    private static final Map<Integer, Identifier> FACES = new HashMap<Integer, Identifier>();

    private FolioCardTextures() {
    }

    static Identifier back() {
        if (backId != null) return backId;
        NativeImage img = new NativeImage(W, H, false);
        fill(img, 0, 0, W, H, argb(0xFF1A222E));
        border(img, 1, 1, W - 2, H - 2, 2, argb(0xFFDAA952));
        fill(img, 5, 5, W - 10, H - 10, argb(0xFF153835));
        border(img, 7, 7, W - 14, H - 14, 1, argb(0xFF83C7A7));
        // Subtle diamond filigree grid
        for (int y = 12; y < H - 12; y += 12) {
            for (int x = 12; x < W - 12; x += 12) {
                diamond(img, x, y, 4, argb(0xFF1E4C46));
            }
        }
        // Central gold compass crest
        diamond(img, W / 2, H / 2, 24, argb(0xFFDAA952));
        diamond(img, W / 2, H / 2, 20, argb(0xFF142A36));
        diamond(img, W / 2, H / 2, 12, argb(0xFF47C7A2));
        diamond(img, W / 2, H / 2, 6, argb(0xFFFFE599));
        // Corner ore dots
        diamond(img, 15, 15, 4, argb(0xFF3BD67C));
        diamond(img, W - 15, 15, 4, argb(0xFFEE5353));
        diamond(img, 15, H - 15, 4, argb(0xFF4E94FF));
        diamond(img, W - 15, H - 15, 4, argb(0xFFC174FF));
        backId = register("folio_back", img);
        return backId;
    }

    static Identifier face(int kindIndex, int oreIndex) {
        if (kindIndex < 0 || kindIndex >= FolioSyncSnapshot.CARD_KINDS.length) {
            return back();
        }
        int safeOre = (oreIndex >= 0 && oreIndex < 4) ? oreIndex : 0;
        int key = (kindIndex << 2) | safeOre;
        Identifier existing = FACES.get(key);
        if (existing != null) return existing;

        FolioId kind = FolioSyncSnapshot.kindByIndex(kindIndex);
        Card.Ore ore = Card.Ore.values()[safeOre];
        int baseRgb = FolioClient.cardTint(kind);
        int oreRgb = FolioClient.oreColor(ore);
        int lightRgb = brighten(baseRgb, 28);
        int darkRgb = darken(baseRgb, 20);

        NativeImage img = new NativeImage(W, H, false);
        // Outer parchment rim + inner colored frame
        fill(img, 0, 0, W, H, argb(0xFFEDE2CC));
        border(img, 0, 0, W, H, 2, argb(0xFF2B201C));
        fill(img, 4, 4, W - 8, H - 8, argb(0xFF000000 | baseRgb));
        // Top header band & bottom footer band
        fill(img, 4, 4, W - 8, 22, argb(0xFF000000 | darkRgb));
        fill(img, 4, H - 24, W - 8, 20, argb(0xFF000000 | darkRgb));
        // Art medallion backdrop in center
        fill(img, 10, 28, W - 20, 62, argb(0xFF000000 | lightRgb));
        border(img, 10, 28, W - 20, 62, 1, argb(0xFF000000 | oreRgb));
        border(img, 4, 4, W - 8, H - 8, 1, argb(0xFFDAA952));

        // Ore gems in top-left and bottom-right corners
        drawOreGem(img, 14, 15, oreRgb);
        drawOreGem(img, W - 14, H - 14, oreRgb);

        // Stylized silhouette icon inside medallion (centered at 48, 59)
        drawCardEmblem(img, kind, W / 2, 59, oreRgb);

        Identifier registered = register("folio_face_" + kindIndex + "_" + safeOre, img);
        FACES.put(key, registered);
        return registered;
    }

    private static Identifier register(String name, NativeImage img) {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.getTextureManager().registerDynamicTexture(name, new NativeImageBackedTexture(img));
    }

    private static void drawOreGem(NativeImage img, int cx, int cy, int rgb) {
        diamond(img, cx, cy, 7, argb(0xFF141820));
        diamond(img, cx, cy, 6, argb(0xFF000000 | rgb));
        diamond(img, cx - 1, cy - 1, 2, argb(0xFFFFFFFF));
    }

    private static void drawCardEmblem(NativeImage img, FolioId kind, int cx, int cy, int accentRgb) {
        int gold = argb(0xFFFFE078);
        int steel = argb(0xFFD8E6F2);
        int wood = argb(0xFFA66C3E);
        int accent = argb(0xFF000000 | accentRgb);
        int shadow = argb(0xFF111822);

        if (kind == null) {
            diamond(img, cx, cy, 16, gold);
            return;
        }
        if (kind.equals(Card.ATTACK) || kind.equals(Card.SWORD)) {
            int blade = kind.equals(Card.SWORD) ? argb(0xFF5EEAD4) : steel;
            for (int d = -18; d <= 14; d++) {
                fill(img, cx + d - 2, cy - d - 2, 5, 5, blade);
            }
            fill(img, cx - 14, cy + 4, 14, 4, gold);
            fill(img, cx - 16, cy + 12, 8, 5, wood);
        } else if (kind.equals(Card.BLOCK) || kind.equals(Card.PLATE)) {
            int rim = kind.equals(Card.PLATE) ? argb(0xFF5EEAD4) : gold;
            fill(img, cx - 16, cy - 18, 32, 24, rim);
            fill(img, cx - 12, cy - 14, 24, 18, argb(0xFF28557E));
            for (int dy = 0; dy < 12; dy++) {
                int half = Math.max(1, 16 - dy * 16 / 12);
                fill(img, cx - half, cy + 6 + dy, half * 2, 1, rim);
            }
            diamond(img, cx, cy - 2, 6, accent);
        } else if (kind.equals(Card.APPLE)) {
            fill(img, cx - 14, cy - 10, 28, 22, gold);
            fill(img, cx - 10, cy - 14, 20, 28, gold);
            fill(img, cx - 7, cy - 8, 6, 6, argb(0xFFFFF7CC));
            fill(img, cx - 2, cy - 20, 4, 7, wood);
            fill(img, cx + 2, cy - 19, 8, 4, argb(0xFF50C878));
        } else if (kind.equals(Card.TNT)) {
            fill(img, cx - 16, cy - 16, 32, 32, argb(0xFFD94038));
            fill(img, cx - 16, cy - 5, 32, 10, argb(0xFFF2ECE4));
            fill(img, cx - 10, cy - 2, 20, 4, shadow);
        } else if (kind.equals(Card.MILK)) {
            fill(img, cx - 13, cy - 10, 26, 26, steel);
            fill(img, cx - 10, cy - 8, 20, 20, argb(0xFFFAF8F0));
            border(img, cx - 14, cy - 16, 28, 8, 2, steel);
        } else if (kind.equals(Card.CHEST)) {
            fill(img, cx - 17, cy - 13, 34, 26, wood);
            border(img, cx - 17, cy - 13, 34, 26, 2, shadow);
            fill(img, cx - 17, cy - 2, 34, 3, shadow);
            fill(img, cx - 3, cy - 5, 6, 8, gold);
        } else if (kind.equals(Card.HEALING) || kind.equals(Card.HARM) || kind.equals(Card.HUNGER)) {
            int liquid = kind.equals(Card.HEALING) ? argb(0xFFFF5C8A)
                    : kind.equals(Card.HARM) ? argb(0xFF8B2E6B) : argb(0xFF7B9E3E);
            fill(img, cx - 5, cy - 18, 10, 8, steel);
            fill(img, cx - 13, cy - 10, 26, 24, steel);
            fill(img, cx - 10, cy - 4, 20, 15, liquid);
            fill(img, cx - 6, cy - 1, 4, 5, argb(0xFFFFFFFF));
        } else if (kind.equals(Card.PEARL)) {
            diamond(img, cx, cy, 17, argb(0xFF0E4D45));
            diamond(img, cx, cy, 13, argb(0xFF28B59B));
            diamond(img, cx - 3, cy - 3, 5, argb(0xFFA7F3D0));
        } else if (kind.equals(Card.STORM)) {
            fill(img, cx - 2, cy - 18, 10, 6, gold);
            fill(img, cx - 8, cy - 12, 12, 6, gold);
            fill(img, cx - 12, cy - 6, 20, 6, gold);
            fill(img, cx - 2, cy, 12, 6, gold);
            fill(img, cx - 6, cy + 6, 10, 10, gold);
        } else if (kind.equals(Card.WEB)) {
            for (int d = -16; d <= 16; d++) {
                px(img, cx + d, cy + d, steel);
                px(img, cx + d, cy - d, steel);
                px(img, cx + d, cy, steel);
                px(img, cx, cy + d, steel);
            }
            border(img, cx - 12, cy - 12, 24, 24, 1, steel);
            border(img, cx - 6, cy - 6, 12, 12, 1, steel);
        } else if (kind.equals(Card.TOTEM)) {
            fill(img, cx - 10, cy - 16, 20, 14, gold);
            fill(img, cx - 16, cy - 2, 32, 8, gold);
            fill(img, cx - 7, cy + 6, 14, 12, gold);
            fill(img, cx - 6, cy - 11, 4, 4, argb(0xFF3BD67C));
            fill(img, cx + 2, cy - 11, 4, 4, argb(0xFF3BD67C));
        } else {
            // Rod / Enchant / Crossbow / Trident / Horse / Camel clean emblem
            diamond(img, cx, cy, 18, accent);
            diamond(img, cx, cy, 13, argb(0xFF15202E));
            diamond(img, cx, cy, 8, gold);
        }
    }

    /** NativeImage uses ABGR byte order internally. */
    private static int argb(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    private static int brighten(int rgb, int delta) {
        int r = Math.min(255, ((rgb >> 16) & 0xFF) + delta);
        int g = Math.min(255, ((rgb >> 8) & 0xFF) + delta);
        int b = Math.min(255, (rgb & 0xFF) + delta);
        return (r << 16) | (g << 8) | b;
    }

    private static int darken(int rgb, int delta) {
        int r = Math.max(0, ((rgb >> 16) & 0xFF) - delta);
        int g = Math.max(0, ((rgb >> 8) & 0xFF) - delta);
        int b = Math.max(0, (rgb & 0xFF) - delta);
        return (r << 16) | (g << 8) | b;
    }

    private static void px(NativeImage img, int x, int y, int abgr) {
        if (x >= 0 && x < W && y >= 0 && y < H) {
            img.setColor(x, y, abgr);
        }
    }

    private static void fill(NativeImage img, int x, int y, int w, int h, int abgr) {
        for (int yy = Math.max(0, y); yy < Math.min(H, y + h); yy++) {
            for (int xx = Math.max(0, x); xx < Math.min(W, x + w); xx++) {
                img.setColor(xx, yy, abgr);
            }
        }
    }

    private static void border(NativeImage img, int x, int y, int w, int h, int t, int abgr) {
        fill(img, x, y, w, t, abgr);
        fill(img, x, y + h - t, w, t, abgr);
        fill(img, x, y, t, h, abgr);
        fill(img, x + w - t, y, t, h, abgr);
    }

    private static void diamond(NativeImage img, int cx, int cy, int r, int abgr) {
        for (int dy = -r; dy <= r; dy++) {
            int span = r - Math.abs(dy);
            fill(img, cx - span, cy + dy, span * 2 + 1, 1, abgr);
        }
    }
}
