package com.blackice.bc1;
import org.junit.Test;
import static org.junit.Assert.*;
public class UiGuardianRulesTest {
    @Test public void overlapsOnlyWhenBothAxesExceedTolerance(){
        assertTrue(UiGuardianRules.overlap(0,0,100,100,80,80,140,140,1));
        assertFalse(UiGuardianRules.overlap(0,0,100,100,100,0,200,100,1));
        assertFalse(UiGuardianRules.overlap(0,0,100,100,99,0,200,100,1));
        assertFalse(UiGuardianRules.overlap(0,0,100,100,0,101,100,200,1));
    }
    @Test public void tightGapRequiresAlignedNonOverlappingActions(){
        assertTrue(UiGuardianRules.tightGap(0,0,48,48,48,0,96,48,true,4));
        assertFalse(UiGuardianRules.tightGap(0,0,48,48,52,0,100,48,true,4));
        assertFalse(UiGuardianRules.tightGap(0,0,48,48,46,0,94,48,true,4));
        assertFalse(UiGuardianRules.tightGap(0,0,48,48,49,50,97,98,true,4));
        assertTrue(UiGuardianRules.tightGap(0,0,48,48,0,50,48,98,false,4));
    }
    @Test public void touchTargetsRespectTolerance(){
        assertFalse(UiGuardianRules.undersized(48,48,48,1));
        assertFalse(UiGuardianRules.undersized(47,48,48,1));
        assertTrue(UiGuardianRules.undersized(40,48,48,1));
        assertFalse(UiGuardianRules.undersized(0,48,48,1));
    }
    @Test public void textClippingUsesAvailableContentHeight(){
        assertTrue(UiGuardianRules.clippedText(48,32,1));
        assertFalse(UiGuardianRules.clippedText(33,32,1));
        assertFalse(UiGuardianRules.clippedText(32,32,1));
    }
}
