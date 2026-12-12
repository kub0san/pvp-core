package org.pvpcore.features.practice;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PracticeSubcommandTest {

    @Test
    void parsesCaseInsensitivelyAndFallsBackToOpen() {
        assertEquals(PracticeSubcommand.OPEN, PracticeSubcommand.parse(new String[0]));
        assertEquals(PracticeSubcommand.LOCAL, PracticeSubcommand.parse(new String[]{"local"}));
        assertEquals(PracticeSubcommand.VOID, PracticeSubcommand.parse(new String[]{"VOID"}));
        assertEquals(PracticeSubcommand.RESET, PracticeSubcommand.parse(new String[]{"Reset"}));
        assertEquals(PracticeSubcommand.LEAVE, PracticeSubcommand.parse(new String[]{"leave"}));
        assertEquals(PracticeSubcommand.OPEN, PracticeSubcommand.parse(new String[]{"nonsense"}));
    }
}
