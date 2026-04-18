package com.voidbound.dice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Handles dice rolling mechanics including advantage/disadvantage.
 * Uses SplittableRandom for superior statistical properties over java.util.Random.
 */
public class DiceRoller {

    private final SplittableRandom random = new SplittableRandom();

    /**
     * Roll result containing all dice, kept dice, and total.
     */
    public static class RollResult {
        public final List<Integer> allDice;
        public final List<Integer> keptDice;
        public final int total;

        public RollResult(List<Integer> allDice, List<Integer> keptDice, int total) {
            this.allDice = allDice;
            this.keptDice = keptDice;
            this.total = total;
        }
    }

    /**
     * Roll N dice with Y sides and keep the best/worst X of them.
     *
     * @param diceCount     Total dice to roll
     * @param diceSize      Sides per die
     * @param keepCount     Number of dice to keep
     * @param keepHighest   true = keep highest, false = keep lowest
     * @return RollResult with all rolls and kept rolls
     */
    public RollResult roll(int diceCount, int diceSize, int keepCount, boolean keepHighest) {
        List<Integer> allDice = new ArrayList<>();

        // Roll all dice
        for (int i = 0; i < diceCount; i++) {
            allDice.add(random.nextInt(diceSize) + 1);
        }

        // Sort for selection
        List<Integer> sorted = new ArrayList<>(allDice);
        Collections.sort(sorted);

        // Select kept dice
        List<Integer> keptDice = new ArrayList<>();
        if (keepHighest) {
            // Take highest N
            for (int i = sorted.size() - keepCount; i < sorted.size(); i++) {
                keptDice.add(sorted.get(i));
            }
        } else {
            // Take lowest N
            for (int i = 0; i < keepCount; i++) {
                keptDice.add(sorted.get(i));
            }
        }

        // Calculate total
        int total = keptDice.stream().mapToInt(Integer::intValue).sum();

        return new RollResult(allDice, keptDice, total);
    }

    /**
     * Format a list of integers as comma-separated string.
     */
    public String formatDiceList(List<Integer> dice) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dice.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(dice.get(i));
        }
        return sb.toString();
    }
}
