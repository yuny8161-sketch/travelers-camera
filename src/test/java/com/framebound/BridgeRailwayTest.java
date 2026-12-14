package com.framebound;

import com.framebound.world.BridgeRailwayHelper;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BridgeRailwayTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void straightRailDeckYHasFlatThreeBlockStationsAndSmoothSlopes() {
        int[] levelDeck = BridgeRailwayHelper.computeStraightRailDeckY(64, 64, 24);
        assertEquals(25, levelDeck.length);
        assertEquals(64, levelDeck[0]);
        assertEquals(64, levelDeck[1]);
        assertEquals(64, levelDeck[2]);
        assertEquals(64, levelDeck[22]);
        assertEquals(64, levelDeck[23]);
        assertEquals(64, levelDeck[24]);
        assertTrue(levelDeck[12] >= 64, "Level bridge should retain gentle arch mid-span");

        int[] slopedDeck = BridgeRailwayHelper.computeStraightRailDeckY(64, 72, 24);
        assertEquals(64, slopedDeck[0]);
        assertEquals(64, slopedDeck[1]);
        assertEquals(64, slopedDeck[2]);
        assertEquals(72, slopedDeck[22]);
        assertEquals(72, slopedDeck[23]);
        assertEquals(72, slopedDeck[24]);
        for (int i = 0; i < slopedDeck.length - 1; i++) {
            assertTrue(Math.abs(slopedDeck[i + 1] - slopedDeck[i]) <= 1,
                    "Step between " + i + " and " + (i + 1) + " must be <= 1");
        }
    }

    @Test
    void doglegRailDeckYKeepsStationsAndCornerPlazasFlat() {
        for (int l2 : new int[]{12, 3}) {
            int l1 = 14;
            int l3 = 14;
            int[] deck = BridgeRailwayHelper.computeDoglegRailDeckY(64, 70, l1, l2, l3);
            assertEquals(l1 + l2 + l3 + 1, deck.length);

            // Start & end stations flat
            assertEquals(deck[0], deck[1]);
            assertEquals(deck[1], deck[2]);
            int n = deck.length - 1;
            assertEquals(deck[n], deck[n - 1]);
            assertEquals(deck[n - 1], deck[n - 2]);

            // Corner 1 plaza [l1-2 .. l1+2] flat
            int c1Y = deck[l1];
            for (int i = l1 - 2; i <= l1 + 2; i++) {
                assertEquals(c1Y, deck[i], "Corner 1 plaza must stay flat at idx " + i);
            }
            // Corner 2 plaza [l1+l2-2 .. l1+l2+2] flat
            int c2Y = deck[l1 + l2];
            for (int i = l1 + l2 - 2; i <= l1 + l2 + 2; i++) {
                assertEquals(c2Y, deck[i], "Corner 2 plaza must stay flat at idx " + i);
            }
            for (int i = 0; i < deck.length - 1; i++) {
                assertTrue(Math.abs(deck[i + 1] - deck[i]) <= 1,
                        "Dogleg step at " + i + " must be <= 1 (l2=" + l2 + ")");
            }
        }
    }

    @Test
    void straightRailwayPlansContinuousTrackWithHiddenBoosterLevers() {
        int[] deckY = BridgeRailwayHelper.computeStraightRailDeckY(64, 70, 22);
        BridgeRailwayHelper.RailPlan plan = BridgeRailwayHelper.planStraightRailway(false, 100, 10, deckY);
        List<BridgeRailwayHelper.RailNode> nodes = plan.nodes();
        assertEquals(21, nodes.size());
        assertEquals(Direction.EAST, plan.startLaunchDir());
        assertEquals(Direction.WEST, plan.endLaunchDir());

        // Station brakes & normal isolators
        assertEquals(BridgeRailwayHelper.RailKind.STATION_BRAKE, nodes.get(0).kind());
        assertEquals(BridgeRailwayHelper.RailKind.NORMAL, nodes.get(1).kind());
        assertEquals(BridgeRailwayHelper.RailKind.POWERED_BOOSTER, nodes.get(2).kind());
        assertEquals(BridgeRailwayHelper.RailKind.POWERED_BOOSTER, nodes.get(nodes.size() - 3).kind());
        assertEquals(BridgeRailwayHelper.RailKind.NORMAL, nodes.get(nodes.size() - 2).kind());
        assertEquals(BridgeRailwayHelper.RailKind.STATION_BRAKE, nodes.get(nodes.size() - 1).kind());
        assertFalse(nodes.get(0).hiddenLeverBelow());
        assertFalse(nodes.get(nodes.size() - 1).hiddenLeverBelow());

        assertPathContinuousAndBoostersPowered(nodes);
    }

    @Test
    void doglegRailwayPlansContinuousCurvedPathForAllDirections() {
        for (boolean alongZ : new boolean[]{false, true}) {
            for (int crossDelta : new int[]{10, -10}) {
                int l1 = 12;
                int l2 = Math.abs(crossDelta);
                int l3 = 12;
                int startP = 200;
                int midP = startP + l1;
                int startCross = 50;
                int endCross = startCross + crossDelta;
                int[] deckY = BridgeRailwayHelper.computeDoglegRailDeckY(70, 76, l1, l2, l3);

                BridgeRailwayHelper.RailPlan plan = BridgeRailwayHelper.planDoglegRailway(
                        alongZ, startP, midP, startCross, endCross, l1, l2, l3, deckY
                );
                List<BridgeRailwayHelper.RailNode> nodes = plan.nodes();
                assertPathContinuousAndBoostersPowered(nodes);

                int curvedCount = 0;
                for (BridgeRailwayHelper.RailNode node : nodes) {
                    if (isCurved(node.shape())) {
                        curvedCount++;
                        assertEquals(BridgeRailwayHelper.RailKind.NORMAL, node.kind(),
                                "Curved corner tiles must use regular RailBlock");
                    }
                }
                assertEquals(2, curvedCount,
                        "Dogleg bridge must have exactly 2 curved corner rails (alongZ=" + alongZ + ", delta=" + crossDelta + ")");
            }
        }
    }

    private static void assertPathContinuousAndBoostersPowered(List<BridgeRailwayHelper.RailNode> nodes) {
        int consecutiveBoostersWithoutLever = 0;
        for (int i = 0; i < nodes.size(); i++) {
            BridgeRailwayHelper.RailNode cur = nodes.get(i);
            if (cur.kind() == BridgeRailwayHelper.RailKind.POWERED_BOOSTER) {
                if (cur.hiddenLeverBelow()) {
                    consecutiveBoostersWithoutLever = 0;
                } else {
                    consecutiveBoostersWithoutLever++;
                    assertTrue(consecutiveBoostersWithoutLever <= 6,
                            "Booster run must stay within redstone power range of a hidden lever");
                }
            } else {
                consecutiveBoostersWithoutLever = 0;
            }
            if (i + 1 < nodes.size()) {
                BridgeRailwayHelper.RailNode next = nodes.get(i + 1);
                int manhattan = Math.abs(next.x() - cur.x()) + Math.abs(next.z() - cur.z());
                assertEquals(1, manhattan, "Adjacent rail nodes must be 4-connected at index " + i);
                int dy = Math.abs(next.deckY() - cur.deckY());
                assertTrue(dy <= 1, "Adjacent rail height diff must be <= 1 at index " + i);
                if (dy == 1) {
                    assertTrue(cur.shape().isAscending() || next.shape().isAscending(),
                            "Height change must have ascending rail shape at index " + i);
                    assertFalse(isCurved(cur.shape()), "Curved rail cannot sit on slope at " + i);
                    assertFalse(isCurved(next.shape()), "Curved rail cannot sit on slope at " + (i + 1));
                }
            }
        }
    }

    private static boolean isCurved(RailShape shape) {
        return shape == RailShape.SOUTH_EAST
                || shape == RailShape.SOUTH_WEST
                || shape == RailShape.NORTH_WEST
                || shape == RailShape.NORTH_EAST;
    }
}
