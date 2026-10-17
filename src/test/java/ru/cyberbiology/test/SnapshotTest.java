package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ru.cyberbiology.test.record.v0.RecordManager;
import ru.cyberbiology.test.record.v0.SnapshotReader;

/**
 * Тесты снимков мира: сохранить -> загрузить в другой мир -> тот же хеш ({@link WorldHash}).
 *
 * Запуск: {@code gradlew.bat test --tests "*SnapshotTest*"} (в Linux/macOS: ./gradlew).
 */
class SnapshotTest
{
	@TempDir
	File dir;

	/** Мир 200x120 с зерном 42 после 1000 поколений: есть живые, органика и пустые клетки. */
	static World grownWorld()
	{
		World world = new World(null, 200, 120, 42);
		world.generateAdam();
		world.runHeadless(1000);
		return world;
	}

	File save(World world) throws IOException
	{
		File file = new File(dir, "test" + SnapshotReader.SNAPSHOT_SUFFIX);
		new RecordManager(world).writeSnapshot(file);
		return file;
	}

	@Test
	void snapshotRoundTripKeepsWorldHash() throws IOException
	{
		World source = grownWorld();
		File file = save(source);

		World target = new World(null, 10, 10, 1); // другой размер: мир должен подстроиться
		target.generateAdam();
		target.loadSnapshot(file, 7);

		assertEquals(source.width, target.width);
		assertEquals(source.height, target.height);
		assertEquals(WorldHash.of(source), WorldHash.of(target));
		assertEquals(0, target.generation);
	}

	@Test
	void sameSnapshotSameSeedGivesSameContinuation() throws IOException
	{
		File file = save(grownWorld());
		World a = new World(null, 1, 1, 1);
		World b = new World(null, 1, 1, 1);
		a.loadSnapshot(file, 5);
		b.loadSnapshot(file, 5);
		a.runHeadless(200);
		b.runHeadless(200);
		assertEquals(WorldHash.of(a), WorldHash.of(b));
		assertEquals(200, a.generation);
	}

	@Test
	void multicellularLinksAreRestored() throws IOException
	{
		World source = new World(null, 20, 10, 1);
		Bot first = GeneTest.put(source, 3, 4, 500, Bot.LV_ALIVE);
		Bot second = GeneTest.put(source, 4, 4, 500, Bot.LV_ALIVE);
		first.mnext = second;
		second.mprev = first;
		File file = save(source);

		World target = new World(null, 5, 5, 1);
		target.loadSnapshot(file, 1);
		Bot a = target.getBot(3, 4);
		Bot b = target.getBot(4, 4);
		assertNotNull(a);
		assertNotNull(b);
		assertSame(b, a.mnext);
		assertSame(a, b.mprev);
		assertNull(a.mprev);
		assertNull(b.mnext);
		assertEquals(WorldHash.of(source), WorldHash.of(target));
	}

	@Test
	void emptyWorldSnapshotLoads() throws IOException
	{
		World source = new World(null, 7, 3, 1);
		File file = save(source);
		World target = new World(null, 20, 20, 1);
		target.generateAdam();
		target.loadSnapshot(file, 1);
		assertEquals(7, target.width);
		assertEquals(3, target.height);
		for (Bot[] column : target.matrix)
			for (Bot bot : column)
				assertNull(bot);
	}

	@Test
	void brokenFileLeavesWorldUntouched() throws IOException
	{
		File good = save(grownWorld());
		byte[] bytes = Files.readAllBytes(good.toPath());
		File broken = new File(dir, "broken" + SnapshotReader.SNAPSHOT_SUFFIX);
		Files.write(broken.toPath(), Arrays.copyOf(bytes, bytes.length / 2));

		World target = new World(null, 30, 20, 1);
		target.generateAdam();
		long before = WorldHash.of(target);
		assertThrows(IOException.class, () -> target.loadSnapshot(broken, 1));
		assertEquals(30, target.width);
		assertEquals(before, WorldHash.of(target));

		File notAZip = new File(dir, "text" + SnapshotReader.SNAPSHOT_SUFFIX);
		Files.writeString(notAZip.toPath(), "это не архив");
		assertThrows(IOException.class, () -> target.loadSnapshot(notAZip, 1));
	}

	/** Команда генома вне 0..63 (или такой же адрес/направление) уронила бы мир на первом ходе: файл отклоняется целиком. */
	@Test
	void invalidBotValuesAreRejected() throws IOException
	{
		World target = new World(null, 30, 20, 1);
		target.generateAdam();
		long before = WorldHash.of(target);
		String[] cases = { "mind", "adr", "direction", "alive" };
		for (String field : cases)
		{
			World source = new World(null, 30, 20, 1);
			source.generateAdam();
			Bot adam = source.matrix[source.width / 2][source.height / 2];
			assertNotNull(adam);
			switch (field)
			{
				case "mind" -> adam.mind[10] = 64;
				case "adr" -> adam.adr = -1;
				case "direction" -> adam.direction = 8;
				default -> adam.alive = 7;
			}
			File bad = new File(dir, field + SnapshotReader.SNAPSHOT_SUFFIX);
			new RecordManager(source).writeSnapshot(bad);
			assertThrows(IOException.class, () -> target.loadSnapshot(bad, 1), field);
			assertEquals(before, WorldHash.of(target), field);
		}
	}

	@Test
	void resetWorldStartsOverWithGivenSizeAndSeed()
	{
		World world = grownWorld();
		world.resetWorld(50, 40, 42);
		assertEquals(50, world.width);
		assertEquals(40, world.height);
		assertEquals(0, world.generation);
		assertEquals(42, world.getSeed());
		World fresh = new World(null, 50, 40, 42);
		fresh.generateAdam();
		assertEquals(WorldHash.of(fresh), WorldHash.of(world));
	}

	@Test
	void headlessWorldHasNoPropertiesButReportsErrorsWithoutNpe()
	{
		World world = new World(null, 5, 5, 1);
		assertNull(world.getProperties());
		world.reportError("тест: сообщение об ошибке без окна");
	}

	/**
	 * Загрузка снимка в мир с работающим потоком. Правка сама ставит мир на паузу (как это делает
	 * UI: пауза приходит вместе с правкой), а поток к этому моменту уже решил считать поколение:
	 * лишнего поколения быть не должно, иначе мир после загрузки отличался бы от снимка.
	 */
	@Test
	void loadIntoRunningWorldStaysAtSnapshot() throws Exception
	{
		World source = grownWorld();
		File file = save(source);
		long expected = WorldHash.of(source);

		World live = new World(null, 40, 30, 3);
		live.generateAdam();
		try
		{
			for (int round = 0; round < 20; round++)
			{
				live.resume(); // неограниченная скорость: поток считает поколения без остановки
				Thread.sleep(5);
				live.enqueue(w ->
				{
					w.pause();
					try
					{
						w.loadSnapshot(file, 9);
					} catch (IOException e)
					{
						throw new IllegalStateException(e);
					}
				});
				Thread.sleep(30); // чтение должно попасть в другую итерацию потока, после возможного лишнего поколения
				CountDownLatch done = new CountDownLatch(1);
				long[] hash = new long[1];
				int[] generation = new int[1];
				live.enqueueRead(w ->
				{
					hash[0] = WorldHash.of(w);
					generation[0] = w.generation;
					done.countDown();
				});
				assertTrue(done.await(10, TimeUnit.SECONDS));
				assertEquals(expected, hash[0], "раунд " + round);
				assertEquals(0, generation[0], "раунд " + round);
				assertTrue(live.isPaused());
			}
		} finally
		{
			live.shutdown();
		}
	}
}
