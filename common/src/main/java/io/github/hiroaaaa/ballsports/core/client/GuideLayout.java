package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Pure Java 8 pagination engine for the double-page Rhythm of the Racket guidebook.
 * Every chapter uses a unified four-section template:
 * Overview & Setup -> Core Rules & Scoring -> Controls, Keys & Commands -> Tactics & Pitfalls.
 */
final class GuideLayout {
    // Drawn at 80% on each 124 by 156 paper inset.
    static final int WIDTH = 155, HEIGHT = 195;
    static final int CHAPTER_COUNT = 20;
    static final int LINK_PAGE_COL_W = 20;
    static final String PREFIX = "guide.ballsports.";
    enum Kind { TITLE, TAG, HEADER, BODY, LINK, GRID, ITEMS }

    static final class Row {
        final Kind kind;
        final String key, text;
        final int x, height, link;
        final boolean underline;
        int y, gap;

        Row(Kind kind, String key, String text, int x, int height, int link, boolean underline) {
            this.kind = kind;
            this.key = key;
            this.text = text;
            this.x = x;
            this.height = height;
            this.link = link;
            this.underline = underline;
        }
    }

    final List<List<Row>> pages = new ArrayList<List<Row>>();
    final int indexSpread, linkWidth;
    final int[] starts = new int[CHAPTER_COUNT + 1];
    private final Function<String, String> translate;
    private final ToIntFunction<String> width;
    private final int line;
    private int used;
    private final List<Row> pending = new ArrayList<Row>();

    GuideLayout(Function<String, String> translate, ToIntFunction<String> width, int fontHeight) {
        this.translate = translate;
        this.width = width;
        this.line = fontHeight + 3;
        linkWidth = Math.max(LINK_PAGE_COL_W, width.applyAsInt("888") + 2);

        // Cover & quickstart page (Spread 0, Left)
        title("cover.title");
        tag("cover.version");
        body("cover.subtitle");
        header("preface.h1");
        body("preface.b1");
        header("preface.h2");
        body("preface.b2");
        body("preface.tip");

        // Wider fonts can push the preface onto a second page.
        pageBreak();
        indexSpread = pages.size() / 2;
        title("toc.title");
        group("general", 1);
        group("sports", 2, 3, 4, 5, 6, 7, 8, 9, 10);
        group("board", 11, 12, 13, 14, 15, 16, 17, 18);
        group("arcade", 19, 20);
        body("toc.hint");

        chapters();
    }

    private void pageBreak() {
        used = 0;
    }

    private void group(String name, int... ids) {
        header("toc.cat." + name);
        for (int id : ids) {
            wrap(Kind.LINK, PREFIX + "toc.ch" + id, id);
        }
    }

    private void chapter(int id) {
        pageBreak();
        starts[id] = pages.size();
    }

    private void title(String key) { wrap(Kind.TITLE, PREFIX + key, 0); }
    private void tag(String key) { wrap(Kind.TAG, PREFIX + key, 0); }
    private void header(String key) { wrap(Kind.HEADER, PREFIX + key, 0); }
    private void body(String key) { wrap(Kind.BODY, PREFIX + key, 0); }

    private void fourSections(String slug, String tierKey) {
        tag(tierKey);
        header("sec.overview");
        body(slug + ".s1");
        header("sec.rules");
        body(slug + ".s2");
        header("sec.controls");
        body(slug + ".s3");
        header("sec.tips");
        body(slug + ".s4");
    }

    private void wrap(Kind kind, String key, int link) {
        int indent = (kind == Kind.BODY || kind == Kind.LINK) ? 6 : (kind == Kind.HEADER ? 5 : (kind == Kind.TAG ? 3 : 0));
        int rightPad = (kind == Kind.LINK) ? linkWidth : (kind == Kind.TAG ? 3 : 0);
        int maxTextW = WIDTH - indent - rightPad;
        int startPendingIdx = pending.size();
        String[] paragraphs = translate.apply(key).split("\\n");
        List<Row> produced = new ArrayList<Row>();

        for (String paragraph : paragraphs) {
            String rest = paragraph.trim();
            while (!rest.isEmpty()) {
                int end = 0, space = 0;
                while (end < rest.length()) {
                    int next = rest.offsetByCodePoints(end, 1);
                    if (width.applyAsInt(rest.substring(0, next)) > maxTextW) break;
                    if (rest.charAt(end) == ' ') space = next;
                    end = next;
                }
                if (end == 0) throw new IllegalArgumentException(key);
                if (end < rest.length() && space > end / 2 && rest.charAt(end) < 128) end = space;
                String text = rest.substring(0, end).trim();
                rest = rest.substring(end).trim();
                produced.add(new Row(kind, key, text, indent, line, link, false));
            }
        }

        boolean defer = (kind == Kind.TITLE || kind == Kind.TAG || kind == Kind.HEADER);
        for (int i = 0; i < produced.size(); i++) {
            Row r = produced.get(i);
            boolean last = (i == produced.size() - 1);
            Row row = (kind == Kind.TITLE && last)
                    ? new Row(r.kind, r.key, r.text, r.x, r.height, r.link, true)
                    : r;
            if (defer) {
                pending.add(row);
            } else {
                add(row);
            }
        }

        if (defer) {
            if (pending.size() > startPendingIdx) {
                pending.get(pending.size() - 1).gap = (kind == Kind.TITLE ? 3 : 2);
            }
        } else {
            used += 2;
        }
    }

    // Keep consecutive title/tag/headings attached to the first body line or crafting grid.
    private void add(Row row) {
        int need = row.height;
        for (Row header : pending) need += header.height + header.gap;
        if (used + need > HEIGHT) used = 0;
        pending.add(row);
        for (Row item : pending) {
            if (used + item.height > HEIGHT) used = 0;
            if (used == 0) pages.add(new ArrayList<Row>());
            item.y = used;
            pages.get(pages.size() - 1).add(item);
            used += item.height + item.gap;
        }
        pending.clear();
    }

    private void recipeHeader() {
        header("sec.recipes");
    }

    private void recipe(String key) {
        header(key);
        add(new Row(Kind.GRID, key, "", 0, 54, 0, false));
    }

    private void items(String key) {
        add(new Row(Kind.ITEMS, key, "", 0, 20, 0, false));
    }

    private void chapters() {
        // 1. General controls, settings & maid integration
        chapter(1);
        title("c1.title");
        fourSections("c1", "tier.general");
        header("c1.diff.title");
        for (String level : new String[]{"easy", "normal", "hard", "lunatic", "godlike"}) {
            String key = "gui.ballsports.maid.difficulty." + level;
            wrap(Kind.HEADER, key, 0);
            wrap(Kind.BODY, key + ".desc", 0);
        }

        // 2. Ping Pong — basic rules & recipes
        chapter(2);
        title("c2.title");
        fourSections("c2", "tier.basic");
        recipeHeader();
        recipe("recipe.ball");
        recipe("recipe.paddle");
        body("c2.dye_note");
        recipe("recipe.table");
        recipe("recipe.scoreboard");
        recipe("recipe.hall_builder");
        recipe("recipe.court_floor");
        items("floors");

        // 3. Ping Pong — advanced equipment & giant table
        chapter(3);
        title("c3.title");
        fourSections("c3", "tier.adv");
        recipeHeader();
        recipe("recipe.custom_paddle");
        recipe("recipe.racket_workbench");
        items("rubbers");
        for (String rubber : new String[]{"inverted", "short_pips", "medium_pips", "long_pips", "anti_spin"}) {
            wrap(Kind.HEADER, "item.ballsports.rubber_" + rubber, 0);
            body("c3.rubber." + rubber);
        }
        recipe("recipe.giant_pingpong_table");
        recipe("recipe.giant_pingpong_hall");

        // 4. Badminton
        chapter(4);
        title("c4.title");
        fourSections("c4", "tier.mixed");
        recipeHeader();
        recipe("recipe.shuttlecock");
        recipe("recipe.badminton_racket");
        recipe("recipe.badminton_court");
        recipe("recipe.badminton_hall");

        // 5. Indoor Volleyball
        chapter(5);
        title("c5.title");
        fourSections("c5", "tier.basic");
        recipeHeader();
        recipe("recipe.volleyball");
        recipe("recipe.volleyball_court");
        recipe("recipe.volleyball_hall");

        // 6. Beach Volleyball
        chapter(6);
        title("c6.title");
        fourSections("c6", "tier.adv");
        recipeHeader();
        recipe("recipe.beach_volleyball_court");

        // 7. Baseball Batting Practice
        chapter(7);
        title("c7.title");
        fourSections("c7", "tier.basic");
        recipeHeader();
        recipe("recipe.baseball");
        recipe("recipe.baseball_bat");
        recipe("recipe.baseball_glove");
        recipe("recipe.pitching_machine");
        recipe("recipe.home_run_board");
        recipe("recipe.baseball_cage");

        // 8. Billiards & Snooker
        chapter(8);
        title("c8.title");
        fourSections("c8", "tier.mixed");
        recipeHeader();
        recipe("recipe.billiards_table");
        recipe("recipe.billiards_cue");
        recipe("recipe.snooker_table");
        recipe("recipe.billiards_rest_cue");
        recipe("recipe.billiards_hall");
        items("cues");
        body("c8.items_note");

        // 9. Soccer (Sandbox / 3v3 / 5v5 / Penalty Shootout)
        chapter(9);
        title("c9.title");
        fourSections("c9", "tier.mixed");
        recipeHeader();
        recipe("recipe.soccer_ball");
        recipe("recipe.soccer_pitch_builder");

        // 10. Ice Hockey
        chapter(10);
        title("c10.title");
        fourSections("c10", "tier.mixed");
        recipeHeader();
        recipe("recipe.hockey_ice");
        recipe("recipe.hockey_board");
        recipe("recipe.hockey_stick");
        recipe("recipe.hockey_puck");
        recipe("recipe.hockey_rink_builder");

        // 11. Automatic Mahjong — four base rules
        chapter(11);
        title("c11.title");
        fourSections("c11", "tier.basic");
        recipeHeader();
        recipe("recipe.mahjong_table");
        recipe("recipe.mahjong_parlor");

        // 12. Spirit Riichi (Advanced Mahjong preset)
        chapter(12);
        wrap(Kind.TITLE, "screen.ballsports.mahjong.rule.spirit_riichi", 0);
        fourSections("c12", "tier.adv");
        header("c12.skills.title");
        for (MahjongSkill skill : MahjongSkill.values()) {
            wrap(Kind.HEADER, skill.key(), 0);
            wrap(Kind.BODY, skill.key() + ".desc", 0);
        }

        // 13. Mahjong — Maid integration & item wagering
        chapter(13);
        title("c13.title");
        fourSections("c13", "tier.adv");

        // 14. Xiangqi (Chinese Chess)
        chapter(14);
        title("c14.title");
        fourSections("c14", "tier.mixed");
        recipeHeader();
        recipe("recipe.xiangqi_table");
        recipe("recipe.xiangqi_parlor");

        // 15. Card Table — six card games
        chapter(15);
        title("c15.title");
        fourSections("c15", "tier.mixed");
        recipeHeader();
        recipe("recipe.card_table");
        recipe("recipe.card_parlor");

        // 16. Aeroplane Chess (preserves TableHud key guide.ballsports.air.title)
        chapter(16);
        title("air.title");
        fourSections("c16", "tier.mixed");

        // 17. Monopoly (preserves TableHud key guide.ballsports.mono.title)
        chapter(17);
        title("mono.title");
        fourSections("c17", "tier.mixed");

        // 18. Starlight Party (preserves TableHud key guide.ballsports.party.title)
        chapter(18);
        title("party.title");
        fourSections("c18", "tier.mixed");
        header("c18.games.title");
        for (int i = 0; i < 13; i++) {
            wrap(Kind.HEADER, "party.ballsports.game" + i, 0);
            wrap(Kind.BODY, "party.ballsports.hint" + i, 0);
        }

        // 19. Carnival Whac-A-Mole
        chapter(19);
        title("c19.title");
        fourSections("c19", "tier.basic");
        recipeHeader();
        recipe("recipe.toy_hammer_red");
        recipe("recipe.toy_hammer_gold");
        recipe("recipe.whac_a_mole_machine");
        recipe("recipe.whac_stall_builder");

        // 20. Mole Roulette
        chapter(20);
        title("c20.title");
        fourSections("c20", "tier.mixed");
        recipeHeader();
        recipe("recipe.mole_roulette_machine");
    }
}
