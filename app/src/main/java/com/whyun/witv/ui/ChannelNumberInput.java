package com.whyun.witv.ui;

/** Bounded remote-control channel input. Invalid numbers never throw or select another channel. */
final class ChannelNumberInput {
    private final StringBuilder digits = new StringBuilder();
    private boolean overflow;

    void append(int digit) {
        if (digit < 0 || digit > 9) return;
        int maxDigits = 10; // A signed int has at most ten decimal digits.
        // Preserve an invalid/overflow input until the timeout rather than silently tuning a prefix.
        if (digits.length() < maxDigits) digits.append(digit);
        else overflow = true;
    }

    String text() { return overflow ? digits.toString() + "…" : digits.toString(); }

    int consume(int channelCount) {
        String number = digits.toString();
        boolean invalid = overflow;
        clear();
        if (invalid) return -1;
        try {
            int value = Integer.parseInt(number);
            return value >= 1 && value <= channelCount ? value - 1 : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    void clear() { digits.setLength(0); overflow = false; }
}
