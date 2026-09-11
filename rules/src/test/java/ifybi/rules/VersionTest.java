package ifybi.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class VersionTest {
	@Test
	void reportsAVersion() {
		assertFalse(Version.version().isBlank());
		assertEquals(Version.VERSION, Version.version());
	}
}
