package ru.cyberbiology.test.tools;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.tools.Brush.Cell;
import ru.cyberbiology.test.tools.GenomeText.GenomeFormatException;

/**
 * Тесты редактора генома без окна: текстовый формат файла ({@link GenomeText}: запись, разбор, неверный ввод,
 * подписи ячеек) и применение измененного генома к боту через очередь правок мира ({@link WorldEdits#setGenome}).
 *
 * Запуск: {@code gradlew.bat test --tests "*GenomeEditorTest*"}.
 */
class GenomeEditorTest
{
	private static byte[] sample()
	{
		byte[] g = new byte[Bot.MIND_SIZE];
		for (int i = 0; i < g.length; i++)
			g[i] = (byte) ((i * 7 + 3) % Bot.MIND_SIZE);
		return g;
	}

	private static GenomeFormatException fails(String text)
	{
		return assertThrows(GenomeFormatException.class, () -> GenomeText.parse(text), text);
	}

	private static String numbers(int count)
	{
		StringBuilder sb = new StringBuilder(GenomeText.HEADER).append('\n');
		for (int i = 0; i < count; i++)
			sb.append(i % 64).append(' ');
		return sb.toString();
	}

	// ---------------------------- формат ----------------------------

	@Test
	void roundTripKeepsEveryGenome()
	{
		SplittableRandom random = new SplittableRandom(5);
		List<byte[]> genomes = List.of(sample(), GenomePresets.adam(), GenomePresets.predator(), GenomePresets.random(random),
			GenomePresets.random(random), new byte[Bot.MIND_SIZE]);
		for (byte[] g : genomes)
		{
			try
			{
				assertArrayEquals(g, GenomeText.parse(GenomeText.format(g)));
			} catch (GenomeFormatException e)
			{
				throw new AssertionError(e);
			}
		}
	}

	@Test
	void formatIsReadableAndHasHeader()
	{
		String text = GenomeText.format(GenomePresets.adam());
		assertTrue(text.contains(GenomeText.HEADER));
		assertEquals(8, text.lines().filter(l -> l.startsWith("25 25")).count(), "8 строк по 8 чисел");
	}

	@Test
	void roundTripThroughFile(@TempDir Path dir) throws Exception
	{
		Path file = dir.resolve("g.genome.txt");
		GenomeText.save(file, sample());
		assertArrayEquals(sample(), GenomeText.load(file));
	}

	@Test
	void parserAcceptsCommentsCommasWindowsLinesAndBom() throws Exception
	{
		StringBuilder sb = new StringBuilder("﻿# комментарий\r\n\r\n  cyberbiology   GENOME v1  # заголовок\r\n");
		for (int i = 0; i < 64; i++)
			sb.append(i % 2 == 0 ? "\t" : ", ").append(i).append(i % 8 == 7 ? "  # конец строки\r\n" : "");
		byte[] g = GenomeText.parse(sb.toString());
		for (int i = 0; i < 64; i++)
			assertEquals(i, g[i]);
	}

	@Test
	void invalidInputIsRejectedWithUsefulMessages()
	{
		assertTrue(fails("").getMessage().contains("заголов"));
		assertTrue(fails("# только комментарий\n").getMessage().contains("заголов"));
		assertTrue(fails("не геном\n1 2 3").getMessage().contains("Строка 1"));
		assertTrue(fails(numbers(63)).getMessage().contains("63"), "мало чисел");
		assertTrue(fails(numbers(0)).getMessage().contains("0"));
		assertTrue(fails(numbers(64) + "5").getMessage().contains("слишком много"), "лишнее число");
		assertTrue(fails(numbers(63) + "64").getMessage().contains("64"), "вне диапазона");
		assertTrue(fails(numbers(63) + "-1").getMessage().contains("-1"), "отрицательное");
		assertTrue(fails(numbers(63) + "abc").getMessage().contains("abc"), "не число");
		assertTrue(fails(numbers(63) + "1.5").getMessage().contains("1.5"), "дробное");
		assertTrue(fails(numbers(63) + "300000000000").getMessage().contains("не целое"), "переполнение int");
		assertTrue(fails(numbers(63).replace("\n", "\n\n\n") + "x").getMessage().contains("Строка 4"), "номер строки");
	}

	@Test
	void loadReportsMissingAndBinaryFiles(@TempDir Path dir) throws IOException
	{
		Path missing = dir.resolve("нет.txt");
		GenomeFormatException e = assertThrows(GenomeFormatException.class, () -> GenomeText.load(missing));
		assertTrue(e.getMessage().contains("нет.txt"));
		Path binary = dir.resolve("bin.txt");
		Files.write(binary, new byte[] {(byte) 0xff, (byte) 0xfe, (byte) 0xc0, 0x00});
		assertThrows(GenomeFormatException.class, () -> GenomeText.load(binary));
		Path empty = dir.resolve("empty.txt");
		Files.writeString(empty, "", StandardCharsets.UTF_8);
		assertThrows(GenomeFormatException.class, () -> GenomeText.load(empty));
	}

	@Test
	void formatRejectsBadGenomes()
	{
		assertThrows(IllegalArgumentException.class, () -> GenomeText.format(new byte[63]));
		assertThrows(IllegalArgumentException.class, () -> GenomeText.format(null));
		byte[] g = sample();
		g[5] = 64;
		assertThrows(IllegalArgumentException.class, () -> GenomeText.format(g));
		g[5] = -1;
		assertThrows(IllegalArgumentException.class, () -> GenomeText.format(g));
	}

	@Test
	void cellDescriptions()
	{
		assertEquals("фотосинтез", GenomeText.describe(25).replaceAll(".*(фотосинтез).*", "$1"));
		assertEquals("переход +0", GenomeText.describe(0));
		assertEquals("переход +22", GenomeText.describe(22));
		assertTrue(GenomeText.isCommand(25));
		assertFalse(GenomeText.isCommand(5));
		// гены 31 и 49 зарегистрированы (T7), значит это команды, а не переходы
		assertTrue(GenomeText.isCommand(31));
		assertTrue(GenomeText.isCommand(49));
		for (int v = 0; v < Bot.MIND_SIZE; v++)
		{
			String text = GenomeText.describe(v);
			assertFalse(text.isBlank(), "значение " + v);
			assertEquals(GenomeText.isCommand(v), !text.startsWith("переход"), "значение " + v);
		}
		// то же, что показывает осмотр
		byte[] genome = new byte[Bot.MIND_SIZE];
		genome[3] = 28;
		assertTrue(BotInfo.describeCell(genome, 3).endsWith(GenomeText.describe(28)));
	}

	@Test
	void normalizedKeepsRange()
	{
		byte[] g = new byte[Bot.MIND_SIZE];
		g[0] = -1;
		g[1] = 70;
		byte[] n = GenomeText.normalized(g);
		assertEquals(63, n[0]);
		assertEquals(6, n[1]);
		assertThrows(IllegalArgumentException.class, () -> GenomeText.normalized(new byte[3]));
	}

	// ---------------------------- применение к боту ----------------------------

	private static World worldWithBot(byte[] genome)
	{
		World world = new World(null, 30, 20, 1);
		assertNotNull(WorldEdits.placeBot(world, 10, 10, genome));
		return world;
	}

	private static void waitFor(World world, Consumer<World> read)
	{
		CountDownLatch done = new CountDownLatch(1);
		world.enqueueRead(w ->
		{
			read.accept(w);
			done.countDown();
		});
		try
		{
			assertTrue(done.await(10, TimeUnit.SECONDS), "очередь мира не отработала");
		} catch (InterruptedException e)
		{
			throw new AssertionError(e);
		}
	}

	@Test
	void setGenomeChangesLivingBotOnly()
	{
		World world = worldWithBot(GenomePresets.adam());
		Bot bot = world.getBot(10, 10);
		bot.setAdr(7);
		bot.setHealth(321);
		byte[] edited = sample();
		edited[0] = 70; // вне диапазона приводится к 0..63
		assertTrue(WorldEdits.setGenome(world, bot, edited));
		byte[] expected = GenomeText.normalized(edited);
		assertArrayEquals(expected, bot.getMind());
		assertEquals(7, bot.getAdr());
		assertEquals(321, bot.getHealth());

		// органика, пустая клетка, бот не на своем месте
		Bot organic = world.newBot(3, 3);
		organic.setAlive(Bot.LV_ORGANIC_SINK);
		assertFalse(WorldEdits.setGenome(world, organic, edited));
		bot.delete();
		assertFalse(bot.exists());
		assertFalse(WorldEdits.setGenome(world, bot, GenomePresets.adam()), "стертый бот");
		// на освободившуюся клетку поставили другого бота: геном применяется только к «тому же» боту
		Bot other = WorldEdits.placeBot(world, 10, 10, GenomePresets.adam());
		assertFalse(WorldEdits.setGenome(world, bot, edited), "новый бот на месте стертого");
		assertArrayEquals(GenomePresets.adam(), other.getMind());
		assertFalse(WorldEdits.setGenome(world, null, edited));
		assertThrows(IllegalArgumentException.class, () -> WorldEdits.setGenome(world, bot, new byte[5]));
	}

	@Test
	void editedGenomeIsAppliedThroughEditQueueWhilePaused()
	{
		World world = worldWithBot(GenomePresets.adam());
		world.start();
		world.pause();
		Bot bot = world.getBot(10, 10);
		byte[] edited = GenomePresets.predator();
		AtomicBoolean ok = new AtomicBoolean();
		CountDownLatch applied = new CountDownLatch(1);
		world.enqueue(w ->
		{
			ok.set(WorldEdits.setGenome(w, bot, edited));
			applied.countDown();
		});
		try
		{
			assertTrue(applied.await(10, TimeUnit.SECONDS), "правка не применилась на паузе");
		} catch (InterruptedException e)
		{
			throw new AssertionError(e);
		}
		assertTrue(ok.get());
		AtomicReference<byte[]> seen = new AtomicReference<>();
		waitFor(world, w -> seen.set(WorldEdits.readGenome(w, 10, 10)));
		assertArrayEquals(edited, seen.get());
		world.shutdown();
	}

	@Test
	void editedBotBehavesLikeItsNewGenomeWhileRunning()
	{
		// бот-Адам, которому редактором вписали «хищника», действительно начинает есть и ходить
		World world = new World(null, 40, 20, 1);
		Bot prey = WorldEdits.placeBot(world, 21, 10, GenomePresets.adam());
		Bot bot = WorldEdits.placeBot(world, 20, 10, GenomePresets.adam());
		bot.setDirection(3); // вправо: жертва прямо перед ним
		prey.setHealth(100);
		byte[] predator = GenomePresets.predator();
		world.setTargetGenerationsPerSecond(Double.POSITIVE_INFINITY);
		world.start();
		world.pause();
		// пока мир на паузе: правим геном; указатель команд ставим на начало, чтобы цикл «съесть - шагнуть» начался сразу
		world.enqueue(w ->
		{
			WorldEdits.setGenome(w, bot, predator);
			bot.setAdr(0);
		});
		waitFor(world, w -> { });
		world.resume();
		AtomicBoolean preyGone = new AtomicBoolean();
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (!preyGone.get() && System.nanoTime() < deadline)
		{
			waitFor(world, w -> preyGone.set(w.getBot(21, 10) != prey));
			try
			{
				Thread.sleep(10);
			} catch (InterruptedException e)
			{
				throw new AssertionError(e);
			}
		}
		world.pause();
		assertTrue(preyGone.get(), "хищник съел соседа или ушел с места");
		world.shutdown();
	}

	@Test
	void editorBufferRoundTripUsesCustomGenome()
	{
		// «Бот» с набором «Из буфера» ставит ботов именно с отредактированным геномом
		GenomeBuffer buffer = new GenomeBuffer();
		byte[] custom = sample();
		buffer.set(custom, "редактор");
		World world = new World(null, 30, 20, 1);
		int placed = WorldEdits.placeBots(world, List.of(new Cell(4, 4), new Cell(5, 4)), buffer.asPreset());
		assertEquals(2, placed);
		assertArrayEquals(custom, world.getBot(4, 4).getMind());
		assertArrayEquals(custom, world.getBot(5, 4).getMind());
	}
}
