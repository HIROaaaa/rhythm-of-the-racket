package io.github.hiroaaaa.ballsports.card.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EstateArtTest {
    @Test void boardAndCardsFollowClientLanguage() throws Exception {
        for (String lang:new String[]{"zh_cn","zh_hk","zh_tw","lzh","en_us","fr_fr","ja_jp","ko_kr"}) {
            String art=EstateRenderer.artPath(lang);
            assertEquals(lang.startsWith("zh") || lang.equals("lzh")?"estate/zh/":"estate/en/",art);
            for (int i=-3;i<12;i++) {
                String name=i==-3?"estate":i<0?"estate_deck"+(i+2):"event"+i;
                String path="/assets/ballsports/textures/card/"+art+name+".png";
                assertNotNull(getClass().getResource(path),path);
            }
        }
    }
}
