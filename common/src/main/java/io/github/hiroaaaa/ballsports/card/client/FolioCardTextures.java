package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

/**
 * Layered 256x384 PNG texture loader &amp; dynamic compositor for Spirit Folios (Phase 3B).
 *
 * <p>Composites text-free card illustrations ({@code textures/folios/cards/*.png}),
 * category-specific ornate frames ({@code textures/folios/frames/frame_*.png}),
 * and 64x64 ore crystal badges ({@code textures/folios/ores/*.png}) into cached GPU textures
 * shared seamlessly across 2D handheld fans, 3D tabletop cards, draft selection cards, and
 * bottom-right detail popups. Also composites 3B double-gold-frame creature portraits
 * ({@code textures/folios/creatures/*.png}) with red/blue/neutral team frames.</p>
 */
final class FolioCardTextures {
    static final int TEX_W = 256;
    static final int TEX_H = 384;
    static final int ORE_SIZE = 64;

    private static final Identifier CARD_BACK = BallSportsMod.id("textures/folios/frames/card_back.png");
    private static final Identifier FRAME_BASIC = BallSportsMod.id("textures/folios/frames/frame_basic.png");
    private static final Identifier FRAME_ITEM = BallSportsMod.id("textures/folios/frames/frame_item.png");
    private static final Identifier FRAME_GEAR = BallSportsMod.id("textures/folios/frames/frame_gear.png");
    private static final Identifier FRAME_STATUS = BallSportsMod.id("textures/folios/frames/frame_status.png");
    private static final Identifier FRAME_CREATURE_RED = BallSportsMod.id("textures/folios/frames/frame_creature_red.png");
    private static final Identifier FRAME_CREATURE_BLUE = BallSportsMod.id("textures/folios/frames/frame_creature_blue.png");
    private static final Identifier FRAME_CREATURE_NEUTRAL = BallSportsMod.id("textures/folios/frames/frame_creature_neutral.png");

    private static ResourceManager lastResourceManager;
    private static Identifier fallbackBackId;
    private static final Map<Integer, Identifier> FACES = new HashMap<Integer, Identifier>();
    private static final Map<Integer, Identifier> CREATURES = new HashMap<Integer, Identifier>();

    private FolioCardTextures() {
    }

    private static void checkResourceReload(MinecraftClient mc) {
        if (mc == null) return;
        ResourceManager rm = mc.getResourceManager();
        if (rm != lastResourceManager) {
            lastResourceManager = rm;
            FACES.clear();
            CREATURES.clear();
            fallbackBackId = null;
        }
    }

    static Identifier back() {
        MinecraftClient mc = MinecraftClient.getInstance();
        checkResourceReload(mc);
        if (mc != null && mc.getResourceManager().getResource(CARD_BACK).isPresent()) {
            return CARD_BACK;
        }
        if (fallbackBackId != null) return fallbackBackId;
        NativeImage img = new NativeImage(TEX_W, TEX_H, false);
        fill(img, 0, 0, TEX_W, TEX_H, abgr(0xFF153835));
        border(img, 4, 4, TEX_W - 8, TEX_H - 8, 4, abgr(0xFFDAA952));
        fallbackBackId = register("folio_back_fb", img);
        return fallbackBackId;
    }

    static Identifier oreBadge(Card.Ore ore) {
        Card.Ore safe = ore == null ? Card.Ore.EMERALD : ore;
        return BallSportsMod.id("textures/folios/ores/" + safe.name().toLowerCase(Locale.ROOT) + ".png");
    }

    static Identifier rawCardArt(FolioId kind) {
        if (kind == null) return CARD_BACK;
        return BallSportsMod.id("textures/folios/cards/" + kind.path + ".png");
    }

    static Identifier rawCreatureArt(MatchConfig.Trait trait) {
        if (trait == null || trait == MatchConfig.Trait.NONE) return CARD_BACK;
        return BallSportsMod.id("textures/folios/creatures/" + trait.name().toLowerCase(Locale.ROOT) + ".png");
    }

    static Identifier face(int kindIndex, int oreIndex) {
        if (kindIndex < 0 || kindIndex >= FolioSyncSnapshot.CARD_KINDS.length) {
            return back();
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        checkResourceReload(mc);
        int safeOre = (oreIndex >= 0 && oreIndex < 4) ? oreIndex : 0;
        int key = (kindIndex << 2) | safeOre;
        Identifier existing = FACES.get(key);
        if (existing != null) return existing;

        FolioId kind = FolioSyncSnapshot.kindByIndex(kindIndex);
        Card.Ore ore = Card.Ore.values()[safeOre];
        NativeImage composite = compositeCard(mc, kind, ore);
        Identifier registered = register("folio_3b_card_" + kindIndex + "_" + safeOre, composite);
        FACES.put(key, registered);
        return registered;
    }

    /**
     * Returns the composited 256x384 creature portrait with 3B ornate double-layer golden frame.
     *
     * @param trait starter creature
     * @param team  {@code 0} for red team shimmer, {@code 1} for blue team shimmer, {@code -1} for neutral draft
     */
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

        NativeImage composite = compositeCreature(mc, trait, teamKey);
        Identifier registered = register("folio_3b_mob_" + trait.ordinal() + "_" + teamKey, composite);
        CREATURES.put(key, registered);
        return registered;
    }

    private static NativeImage compositeCard(MinecraftClient mc, FolioId kind, Card.Ore ore) {
        NativeImage base = loadPng(mc, rawCardArt(kind));
        if (base == null || base.getWidth() != TEX_W || base.getHeight() != TEX_H) {
            if (base != null) base.close();
            base = buildFallbackCard(kind, ore);
        }
        Identifier frameId = frameForKind(kind);
        NativeImage frame = loadPng(mc, frameId);
        if (frame != null) {
            try {
                alphaCompositeSameSize(base, frame);
            } finally {
                frame.close();
            }
        }
        NativeImage badge = loadPng(mc, oreBadge(ore));
        if (badge != null) {
            try {
                // Place crisp 32x32 ore gem centered inside the frame's top-left diamond socket (28, 32)
                alphaCompositeScaled(base, badge, 12, 16, 32, 32);
            } finally {
                badge.close();
            }
        }
        return base;
    }

    private static NativeImage compositeCreature(MinecraftClient mc, MatchConfig.Trait trait, int teamKey) {
        NativeImage base = loadPng(mc, rawCreatureArt(trait));
        if (base == null || base.getWidth() != TEX_W || base.getHeight() != TEX_H) {
            if (base != null) base.close();
            base = new NativeImage(TEX_W, TEX_H, false);
            int bg = teamKey == 0 ? 0xFF42181E : teamKey == 1 ? 0xFF182A44 : 0xFF22303A;
            fill(base, 0, 0, TEX_W, TEX_H, abgr(bg));
        }
        Identifier frameId = teamKey == 0 ? FRAME_CREATURE_RED
                : teamKey == 1 ? FRAME_CREATURE_BLUE : FRAME_CREATURE_NEUTRAL;
        NativeImage frame = loadPng(mc, frameId);
        if (frame != null) {
            try {
                alphaCompositeSameSize(base, frame);
            } finally {
                frame.close();
            }
        }
        return base;
    }

    private static Identifier frameForKind(FolioId kind) {
        if (kind == null) return FRAME_BASIC;
        if (kind.equals(Card.ATTACK) || kind.equals(Card.BLOCK) || kind.equals(Card.APPLE)) {
            return FRAME_BASIC;
        }
        if (kind.equals(Card.WEB) || kind.equals(Card.HUNGER) || kind.equals(Card.STORM)) {
            return FRAME_STATUS;
        }
        if (kind.equals(Card.CROSSBOW) || kind.equals(Card.SWORD) || kind.equals(Card.TRIDENT)
                || kind.equals(Card.PLATE) || kind.equals(Card.TOTEM)
                || kind.equals(Card.HORSE) || kind.equals(Card.CAMEL)) {
            return FRAME_GEAR;
        }
        return FRAME_ITEM;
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

    private static void alphaCompositeSameSize(NativeImage dst, NativeImage src) {
        int w = Math.min(dst.getWidth(), src.getWidth());
        int h = Math.min(dst.getHeight(), src.getHeight());
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int s = src.getColor(x, y);
                int sa = (s >>> 24) & 0xFF;
                if (sa == 0) continue;
                if (sa == 255) {
                    dst.setColor(x, y, s);
                } else {
                    dst.setColor(x, y, blendAbgr(dst.getColor(x, y), s));
                }
            }
        }
    }

    private static void alphaCompositeScaled(NativeImage dst, NativeImage src, int dx, int dy, int dw, int dh) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        int tw = dst.getWidth();
        int th = dst.getHeight();
        for (int y = 0; y < dh; y++) {
            int py = dy + y;
            if (py < 0 || py >= th) continue;
            int sy = Math.min(sh - 1, (y * sh) / Math.max(1, dh));
            for (int x = 0; x < dw; x++) {
                int px = dx + x;
                if (px < 0 || px >= tw) continue;
                int sx = Math.min(sw - 1, (x * sw) / Math.max(1, dw));
                int s = src.getColor(sx, sy);
                int sa = (s >>> 24) & 0xFF;
                if (sa == 0) continue;
                if (sa == 255) {
                    dst.setColor(px, py, s);
                } else {
                    dst.setColor(px, py, blendAbgr(dst.getColor(px, py), s));
                }
            }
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

    private static NativeImage buildFallbackCard(FolioId kind, Card.Ore ore) {
        NativeImage img = new NativeImage(TEX_W, TEX_H, false);
        int baseRgb = FolioClient.cardTint(kind);
        int oreRgb = FolioClient.oreColor(ore);
        fill(img, 0, 0, TEX_W, TEX_H, abgr(0xFF000000 | baseRgb));
        border(img, 4, 4, TEX_W - 8, TEX_H - 8, 4, abgr(0xFFDAA952));
        border(img, 14, 18, TEX_W - 28, 224, 2, abgr(0xFF000000 | oreRgb));
        return img;
    }

    private static Identifier register(String name, NativeImage img) {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.getTextureManager().registerDynamicTexture(name, new NativeImageBackedTexture(img));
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
