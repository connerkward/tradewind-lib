package io.github.connerkward.tradewindlib;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BannedPiecesTest {
    @Test void onlyTheGlassRoofedGreenhousesGo() {
        assertTrue(BannedPieces.banned("Single[Left[ctov:village/plains_fortified/jobsite/farm]]"));
        assertTrue(BannedPieces.banned("Single[Left[ctov:village/plains_fortified/jobsite/fd_farm]]"));
        assertFalse(BannedPieces.banned("Single[Left[ctov:village/plains/jobsite/farm]]"), "the open farm of the plains village stays");
        assertFalse(BannedPieces.banned("Single[Left[ctov:village/plains_fortified/jobsite/farmhouse]]"));
        assertFalse(BannedPieces.banned("Single[Left[ctov:village/plains_fortified/jobsite/pen]]"));
    }
}
