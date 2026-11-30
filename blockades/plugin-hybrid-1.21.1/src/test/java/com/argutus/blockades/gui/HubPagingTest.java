package com.argutus.blockades.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parity V8: GUI lists page over the full query instead of silently
 * truncating at 45 entries (the text lists are unbounded). The paging
 * math is pinned here; every list view in BlockadesHub slices through
 * these two helpers.
 */
class HubPagingTest {
    @Test void pageCounts() {
        assertEquals(1, BlockadesHub.pageCount(0));
        assertEquals(1, BlockadesHub.pageCount(45));
        assertEquals(2, BlockadesHub.pageCount(46));
        assertEquals(2, BlockadesHub.pageCount(90));
        assertEquals(3, BlockadesHub.pageCount(91));
    }

    @Test void slicesCoverEverythingExactlyOnce() {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < 100; i++) all.add(i);
        assertEquals(45, BlockadesHub.pageSlice(all, 0).size());
        assertEquals(0, BlockadesHub.pageSlice(all, 0).get(0));
        assertEquals(45, BlockadesHub.pageSlice(all, 1).get(0));
        assertEquals(10, BlockadesHub.pageSlice(all, 2).size());
        assertEquals(99, BlockadesHub.pageSlice(all, 2).get(9));
    }

    @Test void outOfRangePagesClamp() {
        List<Integer> all = List.of(1, 2, 3);
        assertEquals(all, BlockadesHub.pageSlice(all, 99));
        assertEquals(all, BlockadesHub.pageSlice(all, -5));
    }

    /**
     * Re-audit N2 (1.0.4): paging state is keyed by player only, so a
     * click-flow transition must reset it - a chained picker opens on
     * page one. Only the in-place re-renders of the view being paged
     * (paging itself, the ship toggles) keep the index.
     */
    @Test void flowTransitionsResetPageButInPlaceRerendersKeepIt() {
        assertTrue(BlockadesHub.keepsPage("page:next"));
        assertTrue(BlockadesHub.keepsPage("page:prev"));
        assertTrue(BlockadesHub.keepsPage("ship:some-id"));
        assertTrue(BlockadesHub.keepsPage("rship:some-id"));
        assertTrue(BlockadesHub.keepsPage("cship:some-id"));
        assertFalse(BlockadesHub.keepsPage("view:hub"));
        assertFalse(BlockadesHub.keepsPage("view:pools"));
        assertFalse(BlockadesHub.keepsPage("commit:war"));
        assertFalse(BlockadesHub.keepsPage("war:some-id"));
        assertFalse(BlockadesHub.keepsPage("port:some-id"));
        assertFalse(BlockadesHub.keepsPage("detail:some-id"));
        assertFalse(BlockadesHub.keepsPage("reinforce:some-id"));
        assertFalse(BlockadesHub.keepsPage("pooldetail:some-id"));
        assertFalse(BlockadesHub.keepsPage("contribute:some-id"));
        assertFalse(BlockadesHub.keepsPage("withdraw:some-id"));
        assertFalse(BlockadesHub.keepsPage("do-commit"));
        assertFalse(BlockadesHub.keepsPage("do-contribute"));
        assertFalse(BlockadesHub.keepsPage("do-reinforce"));
    }
}
