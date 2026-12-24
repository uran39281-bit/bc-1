package com.blackice.bc1.menu;
import org.junit.Test;
import static org.junit.Assert.*;
public class RulerGestureTest {
 @Test public void phoneStripFollowsDragAcrossZero(){RulerGesture g=new RulerGesture(2,100);assertEquals(-3,g.move(150,-.1,-100,100),1e-9);assertEquals(4,g.move(80,-.1,-100,100),1e-9);}
 @Test public void wideRetainsIncreasingRightwardValue(){assertEquals(7,new RulerGesture(2,100).move(150,.1,-100,100),1e-9);}
 @Test public void reversalAtEitherBoundConsumesOverscroll(){RulerGesture g=new RulerGesture(50,0);assertEquals(0,g.move(1000,-1,0,100),0);assertEquals(1,g.move(999,-1,0,100),0);assertEquals(100,g.move(-1000,-1,0,100),0);assertEquals(99,g.move(-999,-1,0,100),0);}
 @Test public void largeScaleHasNoViewportLimit(){assertEquals(9900,new RulerGesture(100,0).move(-9800,-1,5,10000),0);}
 @Test public void axisUsesTouchSlopAndHorizontalDominance(){
  RulerGesture.Direction d=new RulerGesture.Direction(100,20,8);
  assertEquals(RulerGesture.Axis.PENDING,d.move(104,23));
  assertEquals(RulerGesture.Axis.PENDING,d.move(112,28));
  assertEquals(RulerGesture.Axis.HORIZONTAL,d.move(114,27));
 }
 @Test public void verticalIntentRemainsScrollWhenFingerVeers(){
  RulerGesture.Direction d=new RulerGesture.Direction(100,20,8);
  assertEquals(RulerGesture.Axis.VERTICAL,d.move(115,40));
  assertEquals(RulerGesture.Axis.VERTICAL,d.move(190,45));
 }
 @Test public void diagonalBiasFavorsVerticalScroll(){
  assertEquals(RulerGesture.Axis.VERTICAL,new RulerGesture.Direction(100,20,8).move(120,35));
  assertEquals(RulerGesture.Axis.HORIZONTAL,new RulerGesture.Direction(100,20,8).move(80,17));
 }
 @Test public void horizontalIntentRemainsEditUntilGestureEnds(){
  RulerGesture.Direction d=new RulerGesture.Direction(100,20,8);
  assertEquals(RulerGesture.Axis.HORIZONTAL,d.move(130,22));
  assertEquals(RulerGesture.Axis.HORIZONTAL,d.move(102,80));
 }
}
