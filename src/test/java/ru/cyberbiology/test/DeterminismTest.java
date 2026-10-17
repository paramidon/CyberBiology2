package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Тест детерминизма симуляции.
 *
 * Запуск (из корня проекта):
 * <pre>
 *   gradlew.bat test                                    (Windows)
 *   ./gradlew test                                      (остальные)
 *   gradlew.bat test --tests "*DeterminismTest*"        только этот класс
 * </pre>
 *
 * Мир 200x120, зерно 42, один Адам, 3000 поколений без окна. Хеш мира
 * ({@link WorldHash}) сравнивается с зафиксированным значением.
 */
class DeterminismTest
{
	static final int WIDTH = 200;
	static final int HEIGHT = 120;
	static final long SEED = 42;
	static final int GENERATIONS = 3000;

	/*
	 * Ожидаемый хеш мира после GENERATIONS поколений.
	 *
	 * Как обновить, когда правила симуляции изменены СПЕЦИАЛЬНО (T7, T8, ...):
	 *   1. Запустите тест: он упадет и напечатает "actual = 0x...".
	 *   2. Убедитесь, что изменение осознанное, и скопируйте новое значение сюда.
	 *   3. Объясните причину смены хеша в сообщении коммита.
	 * Если вы НЕ меняли правила (рефакторинг, оптимизация), а хеш изменился, значит
	 * вы незаметно изменили поведение: это надо исправить, а не обновлять хеш.
	 */
	static final long EXPECTED_HASH = 0x9213a57715eeab3bL;

	static World run(long seed)
	{
		World world = new World(null, WIDTH, HEIGHT, seed);
		world.generateAdam();
		world.runHeadless(GENERATIONS);
		return world;
	}

	@Test
	void fixedSeedGivesFixedWorld()
	{
		World world = run(SEED);
		long actual = WorldHash.of(world);
		assertEquals(EXPECTED_HASH, actual,
				() -> String.format("хеш мира изменился: actual = 0x%016xL (см. комментарий у EXPECTED_HASH)", actual));
	}

	@Test
	void sameSeedTwiceGivesSameWorld()
	{
		assertEquals(WorldHash.of(run(SEED)), WorldHash.of(run(SEED)));
	}

	@Test
	void differentSeedGivesDifferentWorld()
	{
		assertNotEquals(WorldHash.of(run(SEED)), WorldHash.of(run(SEED + 1)));
	}

	@Test
	void worldIsNotTrivial()
	{
		// хеш пустого или вымершего мира ничего не доказывает
		World world = run(SEED);
		int alive = 0;
		for (Bot[] column : world.matrix)
			for (Bot b : column)
				if (b != null && b.alive == Bot.LV_ALIVE)
					alive++;
		assertTrue(alive > 50, "живых ботов: " + alive);
		assertEquals(GENERATIONS, world.generation);
	}
}
