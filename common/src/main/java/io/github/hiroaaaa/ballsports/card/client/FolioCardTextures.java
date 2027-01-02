package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.FolioCatalog;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

/** Cached nearest-neighbour composites. UVs use vanilla model pixels, scaled to the pack width. */
public final class FolioCardTextures {
    static final int TEX_W = 256;
    static final int TEX_H = 384;

    private static final Card.Ore[] ORES = Card.Ore.values();
    private static ResourceManager lastResourceManager;
    private static Identifier backId;
    private static final Map<Integer, Identifier> FACES = new HashMap<Integer, Identifier>();
    private static final Map<Integer, Identifier> CREATURES = new HashMap<Integer, Identifier>();

    private FolioCardTextures() {
    }

    public static void invalidate() {
        lastResourceManager = null;
    }

    private static void checkResourceReload(MinecraftClient mc) {
        ResourceManager rm = mc.getResourceManager();
        if (rm == lastResourceManager) return;
        lastResourceManager = rm;
        for (Identifier id : FACES.values()) mc.getTextureManager().destroyTexture(id);
        for (Identifier id : CREATURES.values()) mc.getTextureManager().destroyTexture(id);
        if (backId != null) mc.getTextureManager().destroyTexture(backId);
        FACES.clear();
        CREATURES.clear();
        backId = null;
    }

    static Identifier back() {
        checkResourceReload(MinecraftClient.getInstance());
        if (backId == null) {
            NativeImage img = frame(0x153835, 0xDAA952);
            icon(img, FolioCatalog.DIMENSION, 48, 112, 10, 0xFFFFFF);
            backId = register("folio_back", img);
        }
        return backId;
    }

    static Identifier vanilla(String stem) {
        return new Identifier("minecraft", "textures/" + stem + ".png");
    }

    static Identifier oreBadge(Card.Ore ore) {
        return vanilla(FolioCatalog.ore(ore));
    }

    static Identifier face(int kindIndex, int oreIndex) {
        return face(kindIndex, ORES[oreIndex >= 0 && oreIndex < ORES.length ? oreIndex : 0]);
    }

    static Identifier codexFace(int kindIndex) {
        return face(kindIndex, null);
    }

    private static Identifier face(int kindIndex, Card.Ore ore) {
        if (kindIndex < 0 || kindIndex >= FolioSyncSnapshot.CARD_KINDS.length) {
            return back();
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        checkResourceReload(mc);
        // A codex entry describes the kind, independent of the ore on a particular copy.
        int key = kindIndex * (ORES.length + 1) + (ore == null ? ORES.length : ore.ordinal());
        Identifier existing = FACES.get(key);
        if (existing != null) return existing;

        FolioId kind = FolioSyncSnapshot.kindByIndex(kindIndex);
        NativeImage composite = compositeCard(kind, ore);
        Identifier registered = register("folio_card_" + key, composite);
        FACES.put(key, registered);
        return registered;
    }

    static Identifier creature(MatchConfig.Trait trait, int team) {
        if (trait == null || trait == MatchConfig.Trait.NONE) {
            return back();
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        checkResourceReload(mc);
        int teamKey = team == 0 ? 0 : team == 1 ? 1 : 2;
        int key = (trait.ordinal() << 2) | teamKey;
        Identifier existing = CREATURES.get(key);
        if (existing != null) return existing;

        NativeImage composite = compositeCreature(trait, teamKey);
        Identifier registered = register("folio_mob_" + trait.ordinal() + "_" + teamKey, composite);
        CREATURES.put(key, registered);
        return registered;
    }

    private static NativeImage frame(int background, int rim) {
        NativeImage img = new NativeImage(TEX_W, TEX_H, false);
        fill(img, 0, 0, TEX_W, TEX_H, abgr(0xFF000000 | background));
        border(img, 0, 0, TEX_W, TEX_H, 8, abgr(0xFF181721));
        border(img, 9, 9, 238, 366, 5, abgr(0xFF000000 | rim));
        border(img, 20, 20, 216, 344, 2, abgr(0xFF000000 | rim));
        fill(img, 22, 296, 212, 66, abgr(0xFF242031));
        fill(img, 22, 296, 212, 3, abgr(0xFF000000 | rim));
        return img;
    }

    private static NativeImage compositeCard(FolioId kind, Card.Ore ore) {
        String cat = FolioCatalog.category(kind);
        NativeImage img = "basic".equals(cat) ? frame(0xEAD8AF, 0x805432)
                : "gear".equals(cat) ? frame(0x374456, 0xF5CC70)
                : "status".equals(cat) ? frame(0x302544, 0xCB9BF2) : frame(0xC1D2CB, 0x365656);
        String path = FolioCatalog.art(kind);
        if (kind.equals(Card.BLOCK)) {
            crop(img, path, 64, 1, 1, 12, 22, 68, 64, 10);
        } else if (kind.equals(Card.STORM)) {
            // Vanilla lightning_rod north faces. The powered texture is a solid white mask.
            crop(img, path, 16, 0, 0, 4, 4, 102, 72, 13);
            crop(img, path, 16, 0, 4, 2, 12, 115, 124, 13);
        } else if (kind.equals(Card.CHEST)) {
            crop(img, path, 64, 14, 14, 14, 5, 30, 70, 14);
            crop(img, path, 64, 14, 33, 14, 10, 30, 140, 14);
            crop(img, path, 64, 1, 1, 2, 4, 114, 112, 14);
        } else if (kind.equals(Card.HORSE)) {
            crop(img, path, 64, 7, 20, 6, 5, 38, 75, 30);
            crop(img, path, 64, 5, 30, 4, 5, 68, 135, 30);
        } else if (kind.equals(Card.CAMEL)) {
            crop(img, path, 128, 28, 7, 7, 10, 58, 70, 20);
            crop(img, path, 128, 56, 6, 5, 5, 78, 142, 20);
        } else {
            if ("item/potion".equals(path)) {
                int tint = kind.equals(Card.HARM) ? 0x65258F : kind.equals(Card.HEALING) ? 0xFA2839 : 0xB1CF30;
                icon(img, FolioCatalog.LIQUID, 32, 80, 12, tint);
            }
            icon(img, path, 32, 80, 12, 0xFFFFFF);
        }
        if (ore != null) icon(img, FolioCatalog.ore(ore), 24, 24, 3, 0xFFFFFF);
        return img;
    }

    private static NativeImage compositeCreature(MatchConfig.Trait trait, int team) {
        NativeImage img = frame(team == 0 ? 0x702932 : team == 1 ? 0x204774 : 0x294249, 0xF8CD72);
        String path = FolioCatalog.portrait(trait);
        switch (trait) {
            case WARDEN:
                crop(img, path, 128, 10, 42, 16, 16, 32, 72, 12);
                break;
            case WITCH:
                crop(img, path, 64, 8, 8, 8, 10, 72, 126, 14);
                crop(img, path, 64, 26, 2, 2, 4, 114, 210, 14);
                crop(img, path, 64, 10, 74, 10, 2, 58, 108, 14);
                crop(img, path, 64, 7, 83, 7, 4, 79, 60, 14);
                crop(img, path, 64, 4, 91, 4, 4, 86, 32, 8);
                crop(img, path, 64, 1, 96, 1, 2, 90, 24, 6);
                break;
            case VILLAGER:
            case GOLEM:
                int size = trait == MatchConfig.Trait.GOLEM ? 128 : 64;
                crop(img, path, size, 8, 8, 8, 10, 48, 54, 20);
                crop(img, path, size, 26, 2, 2, 4, 108, 174, 20);
                break;
            default:
                crop(img, path, 64, 8, 8, 8, 8, 32, 64, 24);
                if (trait == MatchConfig.Trait.ENDERMAN) {
                    crop(img, FolioCatalog.EYES, 64, 8, 8, 8, 8, 32, 64, 24);
                }
        }
        return img;
    }

    private static void icon(NativeImage dst, String path, int x, int y, int scale, int tint) {
        blit(dst, path, 16, 0, 0, 16, 16, x, y, scale, tint);
    }

    private static void crop(NativeImage dst, String path, int size, int u, int v, int w, int h,
                             int x, int y, int scale) {
        blit(dst, path, size, u, v, w, h, x, y, scale, 0xFFFFFF);
    }

    private static void blit(NativeImage dst, String path, int size, int u, int v, int w, int h,
                             int x, int y, int scale, int tint) {
        try (NativeImage src = loadPng(MinecraftClient.getInstance(), vanilla(path))) {
            if (src == null) return;
            int width = src.getWidth();
            for (int j = 0; j < h * scale; j++) {
                int sy = ((v * scale + j) * width) / (scale * size);
                if (sy >= src.getHeight()) break;
                for (int i = 0; i < w * scale; i++) {
                    int sx = ((u * scale + i) * width) / (scale * size);
                    int pixel = src.getColor(sx, sy);
                    if ((pixel >>> 24) == 0) continue;
                    if (tint != 0xFFFFFF) {
                        int r = (pixel & 255) * (tint >> 16) / 255;
                        int g = ((pixel >> 8) & 255) * ((tint >> 8) & 255) / 255;
                        int b = ((pixel >> 16) & 255) * (tint & 255) / 255;
                        pixel = (pixel & 0xFF000000) | (b << 16) | (g << 8) | r;
                    }
                    dst.setColor(x + i, y + j, blendAbgr(dst.getColor(x + i, y + j), pixel));
                }
            }
        }
    }

    private static NativeImage loadPng(MinecraftClient mc, Identifier id) {
        if (mc == null || id == null) return null;
        try {
            Optional<Resource> res = mc.getResourceManager().getResource(id);
            if (!res.isPresent()) return null;
            try (InputStream in = res.get().getInputStream()) {
                return NativeImage.read(in);
            }
        } catch (IOException ignored) {
            return null;
        }
    }

    private static int blendAbgr(int dst, int src) {
        int sa = (src >>> 24) & 0xFF;
        int inv = 255 - sa;
        int sr = src & 0xFF;
        int sg = (src >>> 8) & 0xFF;
        int sb = (src >>> 16) & 0xFF;
        int dr = dst & 0xFF;
        int dg = (dst >>> 8) & 0xFF;
        int db = (dst >>> 16) & 0xFF;
        int da = (dst >>> 24) & 0xFF;
        int r = (sr * sa + dr * inv) / 255;
        int g = (sg * sa + dg * inv) / 255;
        int b = (sb * sa + db * inv) / 255;
        int a = Math.min(255, sa + (da * inv) / 255);
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    private static Identifier register(String name, NativeImage img) {
        MinecraftClient mc = MinecraftClient.getInstance();
        NativeImageBackedTexture texture = new NativeImageBackedTexture(img);
        texture.setFilter(false, false);
        return mc.getTextureManager().registerDynamicTexture(name, texture);
    }

    private static int abgr(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    private static void fill(NativeImage img, int x, int y, int w, int h, int color) {
        int maxW = img.getWidth();
        int maxH = img.getHeight();
        for (int yy = Math.max(0, y); yy < Math.min(maxH, y + h); yy++) {
            for (int xx = Math.max(0, x); xx < Math.min(maxW, x + w); xx++) {
                img.setColor(xx, yy, color);
            }
        }
    }

    private static void border(NativeImage img, int x, int y, int w, int h, int t, int color) {
        fill(img, x, y, w, t, color);
        fill(img, x, y + h - t, w, t, color);
        fill(img, x, y, t, h, color);
        fill(img, x + w - t, y, t, h, color);
    }
}
