package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.FolioHostBridge;
import java.util.Locale;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * In-game configuration UI for Spirit Folios LLM API settings.
 *
 * <p>Reads and writes strictly to the local {@code config/ballsports-folios-llm.json} file via
 * {@link FolioHostBridge.Provider} with instant hot-reload (no restart needed). Masks API keys
 * on screen and never sends secrets over the network or prints them into logs.</p>
 */
public final class FolioLlmConfigScreen extends Screen {
    private static final String[] SOURCES = { "CUSTOM", "AUTO_TLM_FIRST", "TLM_ONLY", "OFF" };

    private final Screen parent;
    private int panelW;
    private int panelH;
    private int px;
    private int py;

    private String llmSource = "AUTO_TLM_FIRST";
    private String baseUrl = "https://api.openai.com/v1";
    private String apiKey = "";
    private String model = "gpt-4o-mini";
    private String timeoutText = "10000";
    private boolean enableDialogue = true;
    private boolean maskApiKey = true;
    private boolean loaded;

    private TextFieldWidget baseUrlField;
    private TextFieldWidget apiKeyField;
    private TextFieldWidget modelField;
    private TextFieldWidget timeoutField;
    private ButtonWidget sourceBtn;
    private ButtonWidget maskBtn;
    private ButtonWidget dialogueBtn;
    private ButtonWidget testBtn;

    private volatile boolean testing;
    private String statusMessage = "";
    private int statusColor = 0xFFB8D6CC;

    public FolioLlmConfigScreen(Screen parent) {
        super(Text.translatable("folio.ballsports.llm_ui.title"));
        this.parent = parent;
    }

    private void loadInitialOnce() {
        if (loaded) return;
        loaded = true;
        FolioHostBridge.LlmConfigSnapshot snap = FolioHostBridge.provider().readLocalConfig();
        if (snap != null) {
            llmSource = snap.llmSource;
            baseUrl = snap.baseUrl;
            apiKey = snap.apiKey;
            model = snap.model;
            timeoutText = Integer.toString(snap.timeoutMs);
            enableDialogue = snap.enableDialogue;
        }
    }

    private void captureFields() {
        if (baseUrlField != null) baseUrl = baseUrlField.getText().trim();
        if (apiKeyField != null) apiKey = apiKeyField.getText().trim();
        if (modelField != null) model = modelField.getText().trim();
        if (timeoutField != null) timeoutText = timeoutField.getText().trim();
    }

    private FolioHostBridge.LlmConfigSnapshot buildSnapshot() {
        captureFields();
        int timeoutMs = 10000;
        try {
            timeoutMs = Integer.parseInt(timeoutText);
        } catch (NumberFormatException ignored) {
            timeoutMs = 10000;
        }
        if (timeoutMs < 1000) timeoutMs = 1000;
        if (timeoutMs > 60000) timeoutMs = 60000;
        return new FolioHostBridge.LlmConfigSnapshot(
                llmSource, baseUrl, apiKey, model, timeoutMs, enableDialogue);
    }

    @Override
    protected void init() {
        loadInitialOnce();
        if (baseUrlField != null) captureFields();

        panelW = Math.min(344, Math.max(276, width - 16));
        panelH = Math.min(246, Math.max(222, height - 10));
        px = (width - panelW) / 2;
        py = Math.max(5, (height - panelH) / 2);

        int labelW = 68;
        int fieldX = px + 12 + labelW;
        int fieldW = panelW - 24 - labelW;

        // Row 1: Source / Enable mode
        int y1 = py + 26;
        sourceBtn = addDrawableChild(ButtonWidget.builder(sourceLabel(), b -> {
            cycleSource();
            b.setMessage(sourceLabel());
        }).dimensions(fieldX, y1, fieldW, 18).build());

        // Row 2: Provider quick presets
        int y2 = y1 + 22;
        int presetW = (fieldW - 9) / 4;
        addDrawableChild(ButtonWidget.builder(Text.literal("DeepSeek"),
                b -> applyPreset("https://api.deepseek.com/v1", "deepseek-chat"))
                .dimensions(fieldX, y2, presetW, 16).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("OpenAI"),
                b -> applyPreset("https://api.openai.com/v1", "gpt-4o-mini"))
                .dimensions(fieldX + presetW + 3, y2, presetW, 16).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("folio.ballsports.llm_ui.preset_silicon"),
                b -> applyPreset("https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-7B-Instruct"))
                .dimensions(fieldX + (presetW + 3) * 2, y2, presetW, 16).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Ollama"),
                b -> applyPreset("http://127.0.0.1:11434/v1", "qwen2.5:7b"))
                .dimensions(fieldX + (presetW + 3) * 3, y2, fieldW - (presetW + 3) * 3, 16).build());

        // Row 3: Base URL
        int y3 = y2 + 21;
        baseUrlField = new TextFieldWidget(textRenderer, fieldX, y3, fieldW, 17,
                Text.translatable("folio.ballsports.llm_ui.base_url"));
        baseUrlField.setMaxLength(256);
        baseUrlField.setText(baseUrl);
        addDrawableChild(baseUrlField);

        // Row 4: API Key (masked by default with show/hide toggle)
        int y4 = y3 + 22;
        int maskBtnW = 44;
        apiKeyField = new TextFieldWidget(textRenderer, fieldX, y4, fieldW - maskBtnW - 3, 17,
                Text.translatable("folio.ballsports.llm_ui.api_key"));
        apiKeyField.setMaxLength(256);
        apiKeyField.setText(apiKey);
        apiKeyField.setRenderTextProvider((text, firstCharIndex) -> {
            if (!maskApiKey) {
                return OrderedText.styledForwardsVisitedString(text, Style.EMPTY);
            }
            StringBuilder masked = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) masked.append('•');
            return OrderedText.styledForwardsVisitedString(masked.toString(), Style.EMPTY);
        });
        addDrawableChild(apiKeyField);
        maskBtn = addDrawableChild(ButtonWidget.builder(maskLabel(), b -> {
            maskApiKey = !maskApiKey;
            b.setMessage(maskLabel());
        }).dimensions(fieldX + fieldW - maskBtnW, y4, maskBtnW, 17).build());

        // Row 5: Model
        int y5 = y4 + 22;
        modelField = new TextFieldWidget(textRenderer, fieldX, y5, fieldW, 17,
                Text.translatable("folio.ballsports.llm_ui.model"));
        modelField.setMaxLength(128);
        modelField.setText(model);
        addDrawableChild(modelField);

        // Row 6: Timeout (ms) + Dialogue toggle
        int y6 = y5 + 22;
        int halfW = (fieldW - 6) / 2;
        timeoutField = new TextFieldWidget(textRenderer, fieldX, y6, halfW, 17,
                Text.translatable("folio.ballsports.llm_ui.timeout"));
        timeoutField.setMaxLength(6);
        timeoutField.setTextPredicate(s -> s.isEmpty() || s.matches("\\d+"));
        timeoutField.setText(timeoutText);
        addDrawableChild(timeoutField);

        dialogueBtn = addDrawableChild(ButtonWidget.builder(dialogueLabel(), b -> {
            enableDialogue = !enableDialogue;
            b.setMessage(dialogueLabel());
        }).dimensions(fieldX + halfW + 6, y6, fieldW - halfW - 6, 17).build());

        // Bottom actions: Test Connection / Save & Apply / Back
        int btnY = py + panelH - 25;
        int btnW = (panelW - 32) / 3;
        testBtn = addDrawableChild(ButtonWidget.builder(
                Text.translatable("folio.ballsports.llm_ui.test"), b -> runConnectionTest())
                .dimensions(px + 12, btnY, btnW, 18).build());
        testBtn.active = !testing;

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("folio.ballsports.llm_ui.save"), b -> saveConfig())
                .dimensions(px + 16 + btnW, btnY, btnW, 18).build());

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("card.ballsports.back"), b -> close())
                .dimensions(px + 20 + btnW * 2, btnY, panelW - 32 - btnW * 2, 18).build());
    }

    private void cycleSource() {
        int idx = 0;
        for (int i = 0; i < SOURCES.length; i++) {
            if (SOURCES[i].equalsIgnoreCase(llmSource)) {
                idx = i;
                break;
            }
        }
        llmSource = SOURCES[(idx + 1) % SOURCES.length];
    }

    private void applyPreset(String presetUrl, String presetModel) {
        captureFields();
        baseUrl = presetUrl;
        model = presetModel;
        if ("OFF".equalsIgnoreCase(llmSource) || "TLM_ONLY".equalsIgnoreCase(llmSource)) {
            llmSource = "CUSTOM";
        }
        if (baseUrlField != null) baseUrlField.setText(baseUrl);
        if (modelField != null) modelField.setText(model);
        if (sourceBtn != null) sourceBtn.setMessage(sourceLabel());
        statusMessage = Text.translatable("folio.ballsports.llm_ui.preset_applied").getString();
        statusColor = 0xFF9BE6C5;
    }

    private Text sourceLabel() {
        String key = "folio.ballsports.llm_ui.source." + llmSource.toLowerCase(Locale.ROOT);
        Formatting fmt = "OFF".equalsIgnoreCase(llmSource) ? Formatting.RED
                : "CUSTOM".equalsIgnoreCase(llmSource) ? Formatting.GREEN : Formatting.AQUA;
        return Text.translatable(key).formatted(fmt);
    }

    private Text maskLabel() {
        return Text.translatable(maskApiKey
                ? "folio.ballsports.llm_ui.show_key" : "folio.ballsports.llm_ui.hide_key");
    }

    private Text dialogueLabel() {
        return Text.translatable("folio.ballsports.llm_ui.dialogue",
                Text.translatable(enableDialogue ? "card.ballsports.on" : "card.ballsports.off")
                        .formatted(enableDialogue ? Formatting.GREEN : Formatting.RED));
    }

    private void saveConfig() {
        FolioHostBridge.LlmConfigSnapshot snap = buildSnapshot();
        timeoutText = Integer.toString(snap.timeoutMs);
        if (timeoutField != null) timeoutField.setText(timeoutText);
        boolean ok = FolioHostBridge.provider().saveLocalConfig(snap);
        if (ok) {
            statusMessage = Text.translatable("folio.ballsports.llm_ui.saved").getString();
            statusColor = 0xFF6CF2B8;
        } else {
            statusMessage = Text.translatable("folio.ballsports.llm_ui.save_failed").getString();
            statusColor = 0xFFFF827A;
        }
    }

    private void runConnectionTest() {
        if (testing) return;
        FolioHostBridge.LlmConfigSnapshot snap = buildSnapshot();
        testing = true;
        if (testBtn != null) testBtn.active = false;
        statusMessage = Text.translatable("folio.ballsports.llm_ui.testing").getString();
        statusColor = 0xFFFFE18A;

        FolioHostBridge.provider().testConnection(snap).whenComplete((res, err) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                testing = false;
                if (testBtn != null) testBtn.active = true;
                if (err != null) {
                    statusMessage = Text.translatable("folio.ballsports.llm_ui.test_fail",
                            err.getClass().getSimpleName()).getString();
                    statusColor = 0xFFFF827A;
                } else if (res != null && res.startsWith("OK:")) {
                    statusMessage = Text.translatable("folio.ballsports.llm_ui.test_ok",
                            res.substring(3)).getString();
                    statusColor = 0xFF6CF2B8;
                } else {
                    String detail = res != null && res.startsWith("ERR:") ? res.substring(4) : String.valueOf(res);
                    statusMessage = Text.translatable("folio.ballsports.llm_ui.test_fail", detail).getString();
                    statusColor = 0xFFFF827A;
                }
            });
        });
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        if (client != null) {
            client.setScreen(parent);
        }
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) {
        c.fill(px - 1, py - 1, px + panelW + 1, py + panelH + 1, 0xFFDAA952);
        c.fill(px, py, px + panelW, py + panelH, 0xF2121E24);
        c.fill(px, py, px + panelW, py + 20, 0xFF1E4B42);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c, mx, my, delta);
        c.drawCenteredTextWithShadow(textRenderer, title, width / 2, py + 6, 0xFFFFE1A1);

        int lx = px + 12;
        int y1 = py + 26;
        c.drawTextWithShadow(textRenderer, Text.translatable("folio.ballsports.llm_ui.source"), lx, y1 + 5, 0xFFD9EBE4);
        c.drawTextWithShadow(textRenderer, Text.translatable("folio.ballsports.llm_ui.presets"), lx, y1 + 26, 0xFF9AC0B6);
        c.drawTextWithShadow(textRenderer, Text.translatable("folio.ballsports.llm_ui.base_url"), lx, y1 + 48, 0xFFD9EBE4);
        c.drawTextWithShadow(textRenderer, Text.translatable("folio.ballsports.llm_ui.api_key"), lx, y1 + 70, 0xFFD9EBE4);
        c.drawTextWithShadow(textRenderer, Text.translatable("folio.ballsports.llm_ui.model"), lx, y1 + 92, 0xFFD9EBE4);
        c.drawTextWithShadow(textRenderer, Text.translatable("folio.ballsports.llm_ui.timeout"), lx, y1 + 114, 0xFFD9EBE4);

        super.render(c, mx, my, delta);

        // Local-only privacy note & live save/test feedback banner
        int noteY = py + panelH - 54;
        String privacyNote = Text.translatable("folio.ballsports.llm_ui.local_only_note").getString();
        FolioHudRenderer.drawScaledLine(client, c, privacyNote, px + 12, noteY, panelW - 24, 0x99B6BE);

        if (!statusMessage.isEmpty()) {
            FolioHudRenderer.drawScaledLine(client, c, statusMessage, px + 12, noteY + 13, panelW - 24, statusColor & 0xFFFFFF);
        }
    }
}
