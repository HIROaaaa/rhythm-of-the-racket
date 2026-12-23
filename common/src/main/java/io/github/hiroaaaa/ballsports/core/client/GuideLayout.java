package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.mahjong.core.skill.MahjongSkill;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

final class GuideLayout {
    // Drawn at 80% on each 124 by 156 paper inset.
    static final int WIDTH = 155, HEIGHT = 195;
    static final String PREFIX = "guide.ballsports.";
    enum Kind { TITLE, HEADER, BODY, LINK, GRID, ITEMS }

    static final class Row {
        final Kind kind;
        final String key, text;
        final int x, height, link;
        int y, gap;

        Row(Kind kind, String key, String text, int x, int height, int link) {
            this.kind = kind;
            this.key = key;
            this.text = text;
            this.x = x;
            this.height = height;
            this.link = link;
        }
    }

    final List<List<Row>> pages = new ArrayList<>();
    final int[] starts = new int[24];
    private final Function<String,String> translate;
    private final ToIntFunction<String> width;
    private final int line;
    private int used;
    private final List<Row> pending = new ArrayList<>();

    GuideLayout(Function<String,String> translate, ToIntFunction<String> width, int fontHeight) {
        this.translate = translate;
        this.width = width;
        line = fontHeight + 3;
        title("cover.title");
        body("cover.subtitle");
        header("toc.title");
        group("volley",17,18);
        group("pingpong",1,2,3,4,10,11);
        group("badminton",5,6);
        group("billiards",12);
        group("mahjong",8,20,9,13);
        group("general",7,14,15,16,19,21,22,23);
        body("toc.hint");
        header("preface.h1");
        body("preface.b1");
        header("preface.h2");
        body("preface.b2");
        body("preface.tip");
        chapters();
    }

    private void group(String name, int... ids) {
        header("toc.cat." + name);
        for (int id : ids) wrap(Kind.LINK, PREFIX + "toc.ch" + id, id);
    }

    private void chapter(int id) {
        starts[id] = pages.size();
        used = 0;
    }

    private void title(String key) { wrap(Kind.TITLE, PREFIX + key, 0); }
    private void header(String key) { wrap(Kind.HEADER, PREFIX + key, 0); }
    private void body(String key) { wrap(Kind.BODY, PREFIX + key, 0); }

    private void wrap(Kind kind, String key, int link) {
        int indent = kind == Kind.BODY || kind == Kind.LINK ? 6 : 0;
        for (String paragraph : translate.apply(key).split("\\n")) {
            String rest = paragraph.trim();
            while (!rest.isEmpty()) {
                int end = 0, space = 0;
                while (end < rest.length()) {
                    int next = rest.offsetByCodePoints(end,1);
                    if (width.applyAsInt(rest.substring(0,next)) > WIDTH - indent) break;
                    if (rest.charAt(end) == ' ') space = next;
                    end = next;
                }
                if (end == 0) throw new IllegalArgumentException(key);
                if (end < rest.length() && space > end / 2 && rest.charAt(end) < 128) end = space;
                String text = rest.substring(0,end).trim();
                rest = rest.substring(end).trim();
                Row row = new Row(kind,key,text,indent,line,link);
                if (kind == Kind.TITLE || kind == Kind.HEADER) pending.add(row);
                else add(row);
            }
        }
        if (!pending.isEmpty()) pending.get(pending.size()-1).gap = 3;
        else used += 2;
    }

    // Keep consecutive headings with the first line or the entire crafting grid.
    private void add(Row row) {
        int need = row.height;
        for (Row header : pending) need += header.height + header.gap;
        if (used + need > HEIGHT) used = 0;
        pending.add(row);
        for (Row item : pending) {
            if (used + item.height > HEIGHT) used = 0;
            if (used == 0) pages.add(new ArrayList<>());
            item.y = used;
            pages.get(pages.size()-1).add(item);
            used += item.height + item.gap;
        }
        pending.clear();
    }

    private void recipe(String key) {
        header(key);
        add(new Row(Kind.GRID,key,"",0,54,0));
    }

    private void items(String key) {
        add(new Row(Kind.ITEMS,key,"",0,20,0));
    }

    private void chapters() {

        chapter(1);
        title("ch1.left.title");
        header("ch1.h1");
        body("ch1.b1");
        header("ch1.h2");
        body("ch1.b2");
        title("ch1.right.title");
        header("ch1.h3");
        body("ch1.b3");
        header("ch1.h4");
        body("ch1.b4");

        chapter(2);
        title("ch2.left.title");
        header("ch2.h1");
        body("ch2.b1");
        header("ch2.h2");
        body("ch2.b2");
        title("ch2.right.title");
        header("ch2.h3");
        body("ch2.b3");
        header("ch2.h4");
        body("ch2.b4");

        chapter(3);
        title("ch3.left.title");
        recipe("recipe.ball");
        recipe("recipe.paddle");
        body("ch3.dye_note");
        title("ch3.right.title");
        recipe("recipe.table");
        header("ch3.maid_share.h");
        body("ch3.maid_share.b");
        body("ch3.table_note");

        chapter(4);
        title("ch4.left.title");
        recipe("recipe.scoreboard");
        recipe("recipe.hall_builder");
        body("ch4.hall_note");
        recipe("recipe.giant_pingpong_table");
        recipe("recipe.giant_pingpong_hall");
        title("ch4.right.title");
        recipe("recipe.court_floor");
        header("ch4.floor.h");
        body("ch4.floor.b");
        items("floors");

        chapter(5);
        title("ch_badminton.left.title");
        header("ch_badminton.h1");
        body("ch_badminton.b1");
        header("ch_badminton.h2");
        body("ch_badminton.b2");
        title("ch_badminton.right.title");
        recipe("recipe.shuttlecock");
        recipe("recipe.badminton_racket");
        body("ch_badminton.racket_note");

        chapter(6);
        title("ch_hall.left.title");
        recipe("recipe.badminton_court");
        recipe("recipe.badminton_hall");
        title("ch_hall.right.title");
        header("ch_hall.h1");
        body("ch_hall.b1");
        header("ch_hall.h2");
        body("ch_hall.b2");

        chapter(7);
        title("ch5.left.title");
        header("ch5.h1");
        body("ch5.b1");
        header("ch5.h2");
        body("ch5.b2");
        title("ch5.right.title");
        for (String level : new String[]{"easy","normal","hard","lunatic","godlike"}) {
            String key = "gui.ballsports.maid.difficulty." + level;
            wrap(Kind.HEADER,key,0);
            wrap(Kind.BODY,key+".desc",0);
        }

        chapter(8);
        title("ch_mahjong.left.title");
        recipe("recipe.mahjong_table");
        recipe("recipe.mahjong_parlor");
        title("ch_mahjong.right.title");
        header("ch_mahjong.h1");
        body("ch_mahjong.b1");
        header("ch_mahjong.h2");
        body("ch_mahjong.b2");
        header("ch_mahjong.h3");
        body("ch_mahjong.b3");

        chapter(20);
        wrap(Kind.TITLE,"screen.ballsports.mahjong.rule.spirit_riichi",0);
        for (int i = 1; i <= 4; i++) {
            header("spirit.h" + i);
            body("spirit.b" + i);
        }
        for (MahjongSkill skill : MahjongSkill.values()) {
            wrap(Kind.HEADER,skill.key(),0);
            wrap(Kind.BODY,skill.key() + ".desc",0);
        }

        chapter(9);
        title("ch_mahjong_maid.left.title");
        header("ch_mahjong_maid.h1");
        body("ch_mahjong_maid.b1");
        header("ch_mahjong_maid.h2");
        body("ch_mahjong_maid.b2");
        title("ch_mahjong_maid.right.title");
        header("ch_mahjong_maid.h3");
        body("ch_mahjong_maid.b3");
        header("ch_mahjong_maid.h4");
        body("ch_mahjong_maid.b4");

        chapter(15);
        title("cards.left");
        header("cards.h1");
        body("cards.b1");
        header("cards.h2");
        body("cards.b2");
        header("cards.h3");
        body("cards.b3");
        title("cards.right");
        header("cards.h4");
        body("cards.b4");
        header("cards.h5");
        body("cards.b5");
        header("cards.h6");
        body("cards.b6");
        recipe("recipe.card_table");
        recipe("recipe.card_parlor");

        chapter(16);
        title("xiangqi.left");
        recipe("recipe.xiangqi_table");
        recipe("recipe.xiangqi_parlor");
        title("xiangqi.right");
        header("xiangqi.h1");
        body("xiangqi.b1");
        header("xiangqi.h2");
        body("xiangqi.b2");
        header("xiangqi.h3");
        body("xiangqi.b3");
        header("xiangqi.h4");
        body("xiangqi.b4");

        chapter(19);
        title("air.title");
        header("air.h1");
        body("air.b1");
        header("air.h2");
        body("air.b2");
        header("air.h3");
        body("air.b3");
        header("air.h4");
        body("air.b4");
        title("mono.title");
        for (int i=1;i<=6;i++) { header("mono.h"+i); body("mono.b"+i); }

        chapter(21);
        title("party.title");
        for (int i=1;i<=14;i++) { header("party.h"+i); body("party.b"+i); }

        chapter(14);
        title("baseball.left");
        header("baseball.h1");
        body("baseball.b1");
        header("baseball.h2");
        body("baseball.b2");
        title("baseball.right");
        header("baseball.h3");
        body("baseball.b3");
        header("baseball.h4");
        body("baseball.b4");
        title("baseball.recipes");
        recipe("recipe.baseball");
        recipe("recipe.baseball_bat");
        recipe("recipe.baseball_glove");
        recipe("recipe.pitching_machine");
        recipe("recipe.home_run_board");
        recipe("recipe.baseball_cage");

        chapter(13);
        title("ch_mahjong_wager.left.title");
        header("ch_mahjong_wager.h1");
        body("ch_mahjong_wager.b1");
        header("ch_mahjong_wager.h2");
        body("ch_mahjong_wager.b2");
        title("ch_mahjong_wager.right.title");
        header("ch_mahjong_wager.h3");
        body("ch_mahjong_wager.b3");
        header("ch_mahjong_wager.h4");
        body("ch_mahjong_wager.b4");

        chapter(10);
        title("ch_pp_equip.left.title");
        recipe("recipe.custom_paddle");
        header("ch_pp_equip.h1");
        body("ch_pp_equip.b1");
        title("ch_pp_equip.right.title");
        header("ch_pp_equip.h2");
        body("ch_pp_equip.b2");
        header("ch_pp_equip.h3");
        body("ch_pp_equip.b3");
        header("ch_pp_equip.h4");
        body("ch_pp_equip.b4");

        chapter(11);
        title("ch_workbench.left.title");
        recipe("recipe.racket_workbench");
        header("ch_workbench.h1");
        body("ch_workbench.b1");
        header("ch_workbench.h2");
        body("ch_workbench.b2");
        title("ch_workbench.right.title");
        items("rubbers");
        for (String rubber : new String[]{"inverted","short_pips","medium_pips","long_pips","anti_spin"}) {
            wrap(Kind.HEADER,"item.ballsports.rubber_"+rubber,0);
            body("ch_workbench.rubber."+rubber);
        }

        chapter(12);
        title("ch_billiards.left.title");
        recipe("recipe.billiards_table");
        recipe("recipe.billiards_cue");
        recipe("recipe.snooker_table");
        recipe("recipe.billiards_rest_cue");
        recipe("recipe.billiards_hall");
        items("cues");
        body("ch_billiards.items_note");
        title("ch_billiards.right.title");
        header("ch_billiards.h1");
        body("ch_billiards.b1");
        header("ch_billiards.h2");
        body("ch_billiards.b2");
        header("ch_billiards.h3");
        body("ch_billiards.b3");
        header("ch_billiards.h4");
        body("ch_billiards.b4");

        chapter(17);
        title("volley.left");
        for (int i = 1; i <= 7; i++) {
            if (i == 5) title("volley.right");
            header("volley.h"+i);
            body("volley.b"+i);
        }
        recipe("recipe.volleyball");
        recipe("recipe.volleyball_court");
        recipe("recipe.volleyball_hall");
        chapter(18);
        title("beach.left");
        for (int i = 1; i <= 3; i++) {
            header("beach.h"+i);
            body("beach.b"+i);
        }
        recipe("recipe.beach_volleyball_court");
        chapter(22);
        title("whac.left");
        header("whac.h1");
        body("whac.b1");
        header("whac.h2");
        body("whac.b2");
        header("whac.h3");
        body("whac.b3");
        title("whac.recipes");
        recipe("recipe.toy_hammer_red");
        recipe("recipe.toy_hammer_gold");
        recipe("recipe.whac_a_mole_machine");
        recipe("recipe.whac_stall_builder");
        chapter(23);
        title("mole_roulette.left");
        header("mole_roulette.h1");
        body("mole_roulette.b1");
        header("mole_roulette.h2");
        body("mole_roulette.b2");
        body("mole_roulette.hotbar");
        header("mole_roulette.h3");
        body("mole_roulette.b3");
        header("mole_roulette.h4");
        body("mole_roulette.b4");
        title("mole_roulette.recipes");
        recipe("recipe.mole_roulette_machine");
    }
}
