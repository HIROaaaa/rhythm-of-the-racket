package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.FolioCatalog;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/** Reads the fixed deck only. Server turns and response deadlines continue while reading. */
public final class FolioCodexScreen extends Screen {
    private static final String[] TABS = {"codex.cards", "codex.mobs", "codex.rules"};
    private static final String[] FILTERS = {"codex.all", "cat.basic", "cat.item", "cat.gear", "cat.status"};
    private static final String[] RULES = {"codex.dimension", "opt.weather", "opt.enchant"};
    private static final int ROW = 32;
    private final Screen parent;
    private final List<Entry> entries = new ArrayList<Entry>();
    private int tab, filter, selected, scroll, detailScroll, detailMax;
    private int left, top, span, listWidth, rows, columns;

    private static final class Entry {
        final String name;
        final String info;
        final String description;
        final Supplier<Identifier> image;
        final boolean fullCard;

        Entry(String name, String info, String description, Supplier<Identifier> image, boolean fullCard) {
            this.name = name;
            this.info = info;
            this.description = description;
            this.image = image;
            this.fullCard = fullCard;
        }
    }

    private FolioCodexScreen(Screen parent) {
        super(label("codex"));
        this.parent = parent;
    }

    public static void open() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(new FolioCodexScreen(mc.currentScreen));
    }

    private static Text label(String key) {
        return Text.translatable("folio.ballsports." + key);
    }

    private void choose(int page, int category) {
        tab = page;
        filter = category;
        selected = scroll = detailScroll = 0;
        clearAndInit();
    }

    @Override
    protected void init() {
        span = Math.min(width - 16, 550);
        left = (width - span) / 2;
        columns = tab == 0 && span >= 444 ? 2 : 1;
        listWidth = columns == 2 ? 238 : Math.min(158, span / 3);
        top = tab == 0 ? 54 : 32;
        rows = Math.max(1, (height - top - 10) / ROW);
        int w = (span - 46) / 3;
        for (int i = 0; i < TABS.length; i++) {
            final int page = i;
            addDrawableChild(ButtonWidget.builder(label(TABS[i]), b -> choose(page, 0))
                    .dimensions(left + i * w, 6, w - 2, 20).build()).active = i != tab;
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("×"), b -> close())
                .dimensions(left + span - 42, 6, 42, 20).build());
        entries.clear();
        if (tab == 0) {
            int step = span / FILTERS.length;
            for (int i = 0; i < FILTERS.length; i++) {
                final int category = i;
                addDrawableChild(ButtonWidget.builder(label(FILTERS[i]), b -> choose(0, category))
                        .dimensions(left + i * step, 29, step - 2, 18).build()).active = i != filter;
            }
            for (FolioId kind : FolioSyncSnapshot.CARD_KINDS) {
                String category = "cat." + FolioCatalog.category(kind);
                if (filter != 0 && !category.equals(FILTERS[filter])) continue;
                final int index = FolioSyncSnapshot.kindIndex(kind);
                entries.add(new Entry(FolioClient.cardName(index), label(category).getString(),
                        FolioClient.cardDesc(index), () -> FolioCardTextures.codexFace(index), true));
            }
        } else if (tab == 1) {
            for (final MatchConfig.Trait trait : MatchConfig.Trait.values()) {
                if (trait == MatchConfig.Trait.NONE) continue;
                entries.add(new Entry(FolioClient.traitName(trait), "♥ " + trait.health + " · " + FolioClient.traitRole(trait),
                        FolioClient.traitDesc(trait), () -> FolioCardTextures.creature(trait, -1), true));
            }
        } else {
            for (final Card.Ore ore : Card.Ore.values()) {
                entries.add(new Entry(FolioClient.oreName(ore), label("btn.craft").getString(),
                        label("codex.recipe").getString() + " " + FolioClient.oreCraftHint(ore),
                        () -> FolioCardTextures.oreBadge(ore), false));
            }
            String[] icons = {FolioCatalog.DIMENSION, FolioCatalog.CLOCK, FolioCatalog.art(Card.ENCHANT)};
            for (int i = 0; i < RULES.length; i++) {
                final String icon = icons[i];
                entries.add(new Entry(label("codex.rule" + i).getString(), label("codex.rules").getString(),
                        label(RULES[i] + "_tip").getString(), () -> FolioCardTextures.vanilla(icon), false));
            }
        }
        scroll = Math.min(scroll, Math.max(0, rowCount() - rows));
    }

    private int rowCount() {
        return (entries.size() + columns - 1) / columns;
    }

    private int hit(double x, double y) {
        if (x < left || x >= left + listWidth || y < top || y >= top + rows * ROW) return -1;
        int i = (scroll + (int) (y - top) / ROW) * columns + (int) ((x - left) * columns / listWidth);
        return i < entries.size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int index = hit(x, y);
        if (button != 0 || index < 0) return super.mouseClicked(x, y, button);
        selected = index;
        detailScroll = 0;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double vertical) {
        int step = (int) Math.signum(vertical);
        if (x > left + listWidth && detailMax > 0) {
            detailScroll = MathHelper.clamp(detailScroll - step * 2, 0, detailMax);
        } else {
            scroll = MathHelper.clamp(scroll - step, 0, Math.max(0, rowCount() - rows));
        }
        return true;
    }

    private void picture(DrawContext c, Entry e, int x, int y, int w) {
        int h = e.fullCard ? w * 3 / 2 : w;
        c.drawTexture(e.image.get(), x, y, w, h, 0, 0, 256, 384, 256, 384);
        if (e.fullCard && w >= 44) {
            float scale = Math.min(1F, (w - 9F) / Math.max(1, textRenderer.getWidth(e.name)));
            c.getMatrices().push();
            c.getMatrices().translate(x + w / 2F, y + h * 0.86F - 4 * scale, 0);
            c.getMatrices().scale(scale, scale, 1);
            c.drawCenteredTextWithShadow(textRenderer, e.name, 0, 0, 0xFFFFE2A2);
            c.getMatrices().pop();
        }
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c);
        super.render(c, mx, my, delta);
        int right = left + span;
        int bottom = height - 8;
        int split = left + listWidth;
        c.fill(left, top, right, bottom, 0xF0121C29);
        int cell = listWidth / columns;
        for (int i = scroll * columns; i < Math.min(entries.size(), (scroll + rows) * columns); i++) {
            Entry e = entries.get(i);
            int y = top + ROW * (i / columns - scroll);
            int start = left + i % columns * cell;
            c.fill(start, y, start + cell - 3, y + ROW - 1,
                    selected == i ? 0xFF385759 : hit(mx, my) == i ? 0xFF324056 : 0xFF202D3B);
            if (i == selected) c.fill(start, y, start + 2, y + ROW - 1, 0xFFFFCE75);
            picture(c, e, start + 6, y + (e.fullCard ? 2 : 7), 18);
            c.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(e.name, cell - 34),
                    start + 28, y + (tab == 0 ? 5 : 11), i == selected ? 0xFFFFDC94 : 0xFFDEECEE);
            if (tab == 0) {
                c.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(e.info, cell - 34),
                        start + 28, y + 17, 0xFF9EC9BD);
            }
        }
        if (rowCount() > rows) {
            int track = ROW * rows;
            c.fill(split - 2, top + scroll * track / rowCount(), split,
                    top + (scroll + rows) * track / rowCount(), 0xFF90BEBC);
        }
        Entry e = entries.get(selected);
        int w = Math.min(104, Math.min((right - split) / 3, (bottom - top - 24) * 2 / 3));
        picture(c, e, split + 9, top + 12, w);
        int x = split + w + 18;
        int space = right - x - 8;
        List<OrderedText> lines = textRenderer.wrapLines(Text.literal(e.name + "\n" + e.info + "\n\n" + e.description), space);
        int visible = (bottom - top - 20) / 12;
        detailMax = Math.max(0, lines.size() - visible);
        detailScroll = Math.min(detailMax, detailScroll);
        for (int i = detailScroll; i < Math.min(lines.size(), detailScroll + visible); i++) {
            c.drawTextWithShadow(textRenderer, lines.get(i), x, top + 12 + 12 * (i - detailScroll),
                    i == 0 ? 0xFFFFDA86 : i == 1 ? 0xFF8FDAAD : 0xFFE1EBF0);
        }
        if (detailMax > 0) {
            int track = bottom - top;
            c.fill(right - 2, top + detailScroll * track / lines.size(), right,
                    top + (detailScroll + visible) * track / lines.size(), 0xFF90BEBC);
        }
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() { client.setScreen(parent); }
}
