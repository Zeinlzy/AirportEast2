package com.qtz.airporteast2.voice.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VoiceSpeechTextFormatterTest {

    private final VoiceSpeechTextFormatter formatter = new VoiceSpeechTextFormatter();

    @Test
    void spellsPileCodeDigitByDigitForTts() {
        assertEquals("Z 4 4 5 已完成", formatter.normalizeForTts("Z445 已完成"));
    }

    @Test
    void spellsControlPointCodeDigitByDigitForTts() {
        assertEquals("S D C P I 0 7 坐标", formatter.normalizeForTts("SDCPI07 坐标"));
    }

    @Test
    void verbalizesCoordinateDecimalForTts() {
        assertEquals(
                "X 二百五十万五千五百七十五点三零五八，Y 四十八万一千七百三十四点零六五四",
                formatter.normalizeForTts("X：2505575.3058，Y：481734.0654")
        );
    }

    @Test
    void keepsExistingMobileFormatting() {
        assertEquals("电话：1 3 8 0 0 1 3 8 0 0 0", formatter.normalizeForTts("电话：13800138000"));
    }
}
