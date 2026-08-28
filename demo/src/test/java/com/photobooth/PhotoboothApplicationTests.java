package com.photobooth;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Boots the whole Spring context. This is the cheapest possible guard against
 * the class of mistakes that used to plague this project: a bean outside the
 * component-scan root, an unbound @ConfigurationProperties, a missing overlay.
 *
 * It runs against src/test/resources/application.properties, which points the
 * photobooth paths at throwaway folders so the test never depends on a real
 * Windows install or a real camera.
 */
@SpringBootTest
class PhotoboothApplicationTests {

	@Test
	void contextLoads() {
	}

}
