package com.argutus.letters.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The list-paging math (1.0.4, PD-1/PD-2) — the house pattern the hub
 * panels and the recipient picker page on. Before 1.0.4 the panels
 * silently stopped at 45 entries (the picker at 36 players plus the
 * ≤9 faction slots left over), so letters and recipients past the cap
 * were unreachable from the GUI while the text leg listed them all.
 * The pins: a page always exists, a full page is exactly one page,
 * and a remembered page clamps into the list's real range instead of
 * rendering an empty panel over a non-empty list.
 */
class HubPaginationTest {

    @Test
    void pageCountCoversTheWholeList() {
        assertEquals(1, LettersHub.pageCount(0));
        assertEquals(1, LettersHub.pageCount(1));
        assertEquals(1, LettersHub.pageCount(LettersHub.PAGE_SIZE));
        assertEquals(2, LettersHub.pageCount(LettersHub.PAGE_SIZE + 1));
        assertEquals(2, LettersHub.pageCount(2 * LettersHub.PAGE_SIZE));
        assertEquals(3, LettersHub.pageCount(2 * LettersHub.PAGE_SIZE + 1));
    }

    @Test
    void clampedPageNeverPointsPastTheEnd() {
        assertEquals(0, LettersHub.clampedPage(0, 0));
        assertEquals(0, LettersHub.clampedPage(7, 0));
        assertEquals(0, LettersHub.clampedPage(-3, 100));
        assertEquals(1, LettersHub.clampedPage(1, LettersHub.PAGE_SIZE + 1));
        assertEquals(1, LettersHub.clampedPage(9, LettersHub.PAGE_SIZE + 1));
        assertEquals(2, LettersHub.clampedPage(2, 200));
    }
}
