package com.konfigyr.pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.PatternSyntaxException;

import static com.konfigyr.pattern.RE2PatternMatcher.MAX_PATTERN_LENGTH;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

class PatternMatcherTest {

	@Test
	@DisplayName("Full-match mode requires the entire input to match")
	void fullMatchRequiresEntireInput() {
		PatternMatcher m = PatternMatcher.compile("^admin$");
		assertThat(m.matches("admin")).isTrue();
		assertThat(m.matches("administrator")).isFalse();
		assertThat(m.matches("xadmin")).isFalse();
	}

	@Test
	@DisplayName("Matcher exposes the source pattern")
	void exposesSourcePattern() {
		assertThat(PatternMatcher.compile("^(admin|editor)$"))
				.returns("^(admin|editor)$", PatternMatcher::pattern)
				.hasToString("^(admin|editor)$");
	}

	@Test
	@DisplayName("Matcher survives Java serialization")
	void serializesAndDeserializes() throws Exception {
		final var bytes = new ByteArrayOutputStream();

		try (var out = new ObjectOutputStream(bytes)) {
			out.writeObject(PatternMatcher.compile("^user-\\d+$"));
		}

		try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			assertThat(in.readObject())
					.isInstanceOfSatisfying(PatternMatcher.class, matcher -> {
						assertThat(matcher.pattern()).isEqualTo("^user-\\d+$");
						assertThat(matcher.matches("user-42")).isTrue();
						assertThat(matcher.matches("user-x")).isFalse();
					});
		}
	}

	@ParameterizedTest(name = "pattern: {0}")
	@ValueSource(strings = { "", " ", "    " })
	@DisplayName("Blank pattern is rejected with NullPointerException")
	void emptyPatternsCanNotCompile(String pattern) {
		assertThatExceptionOfType(PatternSyntaxException.class)
				.isThrownBy(() -> PatternMatcher.compile(pattern))
				.withMessageContaining("The supplied pattern can not be blank");
	}

	@Test
	@DisplayName("Pattern longer than MAX_PATTERN_LENGTH is rejected at compile time")
	void tooLongPatternIsRejectedAtCompileTime() {
		String tooLong = "a".repeat(257);
		assertThatExceptionOfType(PatternSyntaxException.class)
				.isThrownBy(() -> PatternMatcher.compile(tooLong))
				.withMessageContaining("Pattern too long (max %d characters)", MAX_PATTERN_LENGTH)
				.withMessageNotContaining(tooLong);
	}

	@Test
	@DisplayName("Invalid syntax is rejected at compile time")
	void invalidSyntaxIsRejectedAtCompileTime() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> PatternMatcher.compile("(unclosed"))
				.withMessageContaining("(unclosed");
	}

	@Test
	@DisplayName("Lookarounds and backreferences are rejected at compile time")
	void unsupportedSyntaxIsRejectedAtCompileTime() {
		// RE2/J does not support lookarounds or backreferences.
		assertThatExceptionOfType(PatternSyntaxException.class)
				.isThrownBy(() -> PatternMatcher.compile("(?=admin)"));
		assertThatExceptionOfType(PatternSyntaxException.class)
				.isThrownBy(() -> PatternMatcher.compile("(a)\\1"));
	}

	@ValueSource(strings = {
			"((((a{100}){100}){100}){100})",
			"((a{1000}){1000})",
			"(((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((((a)))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))))",
	})
	@ParameterizedTest(name = "too complex pattern: {0}")
	@DisplayName("Patterns that are too large or too deeply nested are rejected at compile time")
	void tooComplexPatternIsRejectedAtCompileTime(String pattern) {
		assertThat(pattern.length()).isLessThanOrEqualTo(MAX_PATTERN_LENGTH);

		await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
				assertThatExceptionOfType(PatternSyntaxException.class)
						.isThrownBy(() -> PatternMatcher.compile(pattern))
		);
	}

	@Test
	@DisplayName("Blank and too long patterns are not reported in the exception")
	void ignoredPatternsAreNotReported() {
		assertThatExceptionOfType(PatternSyntaxException.class)
				.isThrownBy(() -> PatternMatcher.compile(" "))
				.satisfies(ex -> assertThat(ex.getPattern()).isEqualTo("(ignored)"));

		assertThatExceptionOfType(PatternSyntaxException.class)
				.isThrownBy(() -> PatternMatcher.compile("a".repeat(MAX_PATTERN_LENGTH + 1)))
				.satisfies(ex -> assertThat(ex.getPattern()).isEqualTo("(ignored)"));
	}

	@Test
	@DisplayName("Input longer than MAX_INPUT_LENGTH returns false without evaluation")
	void oversizedInputReturnsFalseWithoutEvaluation() {
		PatternMatcher m = PatternMatcher.compile(".*");
		assertThat(m.matches("a".repeat(256))).isTrue();
		assertThat(m.matches("a".repeat(4097))).isFalse();
	}

	/**
	 * ReDoS regression test: the classic catastrophic-backtracking patterns
	 * must complete in bounded time against adversarial near-miss input.
	 * With a backtracking engine these would hang; with RE2/J they are linear.
	 */
	@Test
	@DisplayName("ReDoS regression: catastrophic-backtracking patterns complete within the time budget")
	void catastrophicBacktrackingPatternsCompleteQuickly() {
		PatternMatcher nestedQuantifier = PatternMatcher.compile("(a+)+$");
		PatternMatcher overlappingAlternation = PatternMatcher.compile("(a|a)*b");
		String attack = "a".repeat(64) + "!";

		await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> {
			assertThat(nestedQuantifier.matches(attack)).isFalse();
			assertThat(overlappingAlternation.matches(attack)).isFalse();
		});
	}

	@Test
	@DisplayName("JWT claim style values (string and JSON-serialized boolean claims)")
	void jwtClaimStyleValues() {
		PatternMatcher roles = PatternMatcher.compile("^(admin|editor)$");
		assertThat(roles.matches("admin")).isTrue();
		assertThat(roles.matches("editor")).isTrue();
		assertThat(roles.matches("viewer")).isFalse();
		// Non-string claims are matched against their deterministic JSON
		// serialization, e.g. the boolean claim "true".
		PatternMatcher boolClaim = PatternMatcher.compile("^true$");
		assertThat(boolClaim.matches("true")).isTrue();
	}

	@Test
	@DisplayName("Compiled matcher is thread-safe under concurrent use")
	void threadSafetyUnderConcurrentUse() throws Exception {
		PatternMatcher m = PatternMatcher.compile("^user-\\d{4}$");

		int threads = 8;
		int perThread = 500;

		try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
			List<Future<Boolean>> futures = new ArrayList<>();

			for (int t = 0; t < threads; t++) {
				int offset = t * perThread;
				futures.add(pool.submit(() -> {
					for (int i = 0; i < perThread; i++) {
						String value = "user-" + String.format("%04d", offset + i);
						if (!m.matches(value)) {
							return false;
						}
						if (m.matches("user-abc")) {
							return false;
						}
					}
					return true;
				}));
			}

			for (Future<Boolean> f : futures) {
				assertThat(f.get(10, TimeUnit.SECONDS)).isTrue();
			}
		}
	}

}
