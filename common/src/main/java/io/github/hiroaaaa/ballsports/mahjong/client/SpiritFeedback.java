package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import static io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkillState.*;

final class SpiritFeedback {
    private static final int DURATION = 2400;
    private static BlockPos table;
    private static int seat, serial;
    private static long until;
    private static String message;

    private SpiritFeedback() {}
    static void reset() {
        table = null;
        message = null;
        seat = serial = 0;
        until = 0L;
    }

    static void onSync(MinecraftClient mc, MahjongClientView view) {
        int s = view.getViewerSeat();
        if (mc.world == null || s < 0 || view.skillFeedback() == 0) return;
        BlockPos pos = view.getTablePos();
        MahjongClientView prev = MahjongNetwork.getClientView(pos);
        if (prev != null && prev.getViewerSeat() == s && prev.skillFeedback() == view.skillFeedback()) return;
        table = pos;
        seat = s;
        serial = view.skillFeedback();
        until = now() + DURATION;
        int kind = serial & 255;
        MahjongSkill skill = view.skill(s);
        String key = skill.key() + ".effect";
        switch (kind) {
            case DRAW_BOOST:
                if (skill == MahjongSkill.ORBIT_SHIFT) key = "skill.ballsports.mahjong.orbit_draw";
                break;
            case STACK_GAIN: key = "skill.ballsports.mahjong.stacked"; break;
            case ORBIT_REVEAL: key = "skill.ballsports.mahjong.orbit_reveal"; break;
            case RINSHAN_WIN: key = "skill.ballsports.mahjong.rinshan_win"; break;
            case EVT_SAFEGUARD_WARN: key = "skill.ballsports.mahjong.warning"; break;
            case EVT_SAFEGUARD_BLOCKED: key = "skill.ballsports.mahjong.blocked"; break;
            case EVT_NORMAL:
                if (skill == MahjongSkill.CRIMSON_HOARD) key = "skill.ballsports.mahjong.embers_out";
                break;
            default: break;
        }
        message = Text.translatable(skill.key()).getString() + " · " + Text.translatable(key, view.stacks()).getString();

        // Keep draw cues local: even the timing of an effective draw can betray tenpai.
        double x = pos.getX() + 0.5, y = pos.getY() + 1.22, z = pos.getZ() + 0.5;
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * i / 8;
            mc.world.addParticle(kind == EVT_SAFEGUARD_WARN ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.END_ROD,
                x + 0.52 * Math.cos(a), y, z + 0.52 * Math.sin(a), 0, 0.018, 0);
        }
        if (kind == DRAW_BOOST || kind == STACK_GAIN || kind == ORBIT_REVEAL || kind == EVT_SAFEGUARD_WARN) {
            mc.world.playSound(x, y, z, SoundEvents.BLOCK_AMETHYST_BLOCK_STEP, SoundCategory.BLOCKS, 0.23F, 1.1F, false);
            mc.world.playSound(x, y, z, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS,
                0.22F, kind == EVT_SAFEGUARD_WARN ? 0.72F : 1.52F, false);
        }
    }

    private static long now() { return System.nanoTime() / 1000000L; }

    private static boolean active(MahjongClientView v) {
        return v.getViewerSeat() == seat && v.skillFeedback() == serial && v.getTablePos().equals(table) && now() < until;
    }

    static boolean highlight(MahjongClientView v, int tile) {
        return tile >= 0 && (tile == v.recommendation() || (tile == v.effectTile() && active(v)));
    }

    static void render(DrawContext ctx, TextRenderer font, MahjongClientView v, int left, int width, int y) {
        if (!active(v)) return;
        int tile = v.effectTile();
        int w = font.getWidth(message) + (tile >= 0 ? 30 : 14);
        float scale = Math.min(1F, (width - left - 8F) / w);
        if (scale <= 0) return;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(Math.max(left, (width - w * scale) / 2), y, 0);
        ctx.getMatrices().scale(scale, scale, 1F);
        int x = 0;
        y = 0;
        int accent = (serial & 255) == EVT_SAFEGUARD_WARN ? 0xFFFF9278 : 0xFF82F3CE;
        ctx.fill(x, y, x + w, y + 21, 0xEF10232A);
        ctx.fill(x, y, x + 2, y + 21, accent);
        ctx.fill(x, y + 20, x + (int) (w * Math.max(0, until - now()) / DURATION), y + 21, accent);
        ctx.drawTextWithShadow(font, message, x + 7, y + 6, accent);
        if (tile >= 0) MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(tile), x + w - 18, y + 1, 13, 18);
        ctx.getMatrices().pop();
    }
}
