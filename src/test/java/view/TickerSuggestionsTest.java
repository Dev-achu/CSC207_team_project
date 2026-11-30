package view;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies the dropdown's local ticker matching rules. */
class TickerSuggestionsTest {
    /** Checks that more specific prefixes narrow the results and preserve ticker punctuation. */
    @Test
    void filtersPopularTickersByTheTypedPrefix() {
        assertEquals(List.of("SHOP", "SNOW", "SOFI", "SPOT", "SPY", "SQM"),
                TickerSuggestions.matchingTickers("s"));
        assertEquals(List.of("SU.TRT", "SUI", "SUSL"), TickerSuggestions.matchingTickers(" su "));
        assertEquals(List.of("SU.TRT"), TickerSuggestions.matchingTickers("su."));
        assertEquals(List.of("RY.TRT"), TickerSuggestions.matchingTickers("ry."));
        assertEquals(List.of("TD.TRT"), TickerSuggestions.matchingTickers("td."));
    }

    /** Checks that the popup has no results for empty or unmatched input. */
    @Test
    void blankAndUnmatchedPrefixesHaveNoSuggestions() {
        assertEquals(List.of(), TickerSuggestions.matchingTickers(" "));
        assertEquals(List.of(), TickerSuggestions.matchingTickers("ZZZZ"));
    }
}
