package ru.cyberbiology.test.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.World;
import ru.cyberbiology.test.tools.Brush.Cell;

/**
 * Тесты инструментов редактирования без окна: правки мира ({@link WorldEdits}), кисть ({@link Brush}),
 * геномы ({@link GenomePresets}), буфер и снимок для осмотра ({@link BotInfo}).
 * Правки идут и напрямую (мир без запущенного потока, как в других тестах), и через {@code world.enqueue}
 * на запущенном мире (как делают инструменты в окне).
 *
 * Запуск: {@code gradlew.bat test --tests "*ToolsTest*"}.
 */
class ToolsTest
{
	private static World emptyWorld(int w, int h)
	{
		return new World(null, w, h, 1);
	}

	private static Set<Cell> set(List<Cell> cells)
	{
		return new HashSet<>(cells);
	}

	// ---------------------------- кисть ----------------------------

	@Test
	void squareBrushCoversSizeSquared()
	{
		for (int size : Brush.SIZES)
		{
			List<Cell> cells = new Brush(size, Brush.Shape.SQUARE).cells(20, 20, 50, 50);
			assertEquals(size * size, cells.size(), "размер " + size);
			assertEquals(cells.size(), set(cells).size(), "без повторов");
		}
	}

	@Test
	void circleBrushShapes()
	{
		assertEquals(1, new Brush(1, Brush.Shape.CIRCLE).cells(5, 5, 20, 20).size());
		// размер 3: крест из пяти клеток, углы не входят
		Set<Cell> cross = set(new Brush(3, Brush.Shape.CIRCLE).cells(5, 5, 20, 20));
		assertEquals(Set.of(new Cell(5, 5), new Cell(4, 5), new Cell(6, 5), new Cell(5, 4), new Cell(5, 6)), cross);
		// большие круги меньше квадратов и симметричны
		for (int size : new int[] {5, 9})
		{
			Brush circle = new Brush(size, Brush.Shape.CIRCLE);
			List<Cell> cells = circle.cells(10, 10, 30, 30);
			assertTrue(cells.size() < size * size);
			Set<Cell> s = set(cells);
			for (Cell c : cells)
				assertTrue(s.contains(new Cell(20 - c.x(), 20 - c.y())), "симметрия " + c);
		}
	}

	@Test
	void brushIsClippedToWorld()
	{
		List<Cell> corner = new Brush(5, Brush.Shape.SQUARE).cells(0, 0, 10, 10);
		assertEquals(9, corner.size()); // 3 x 3 внутри мира
		for (Cell c : corner)
			assertTrue(c.x() >= 0 && c.y() >= 0 && c.x() < 10 && c.y() < 10);
		assertTrue(new Brush(3, Brush.Shape.SQUARE).cells(-10, 3, 10, 10).isEmpty());
	}

	@Test
	void strokeHasNoGaps()
	{
		List<Cell> stroke = new Brush(1, Brush.Shape.SQUARE).stroke(2, 2, 12, 5, 50, 50);
		assertEquals(11, stroke.size()); // 11 столбцов, по клетке на столбец
		assertTrue(stroke.contains(new Cell(2, 2)) && stroke.contains(new Cell(12, 5)));
		for (int i = 1; i < stroke.size(); i++)
		{
			Cell a = stroke.get(i - 1), b = stroke.get(i);
			assertTrue(Math.abs(a.x() - b.x()) <= 1 && Math.abs(a.y() - b.y()) <= 1, "соседние клетки");
		}
	}

	@Test
	void evenBrushSizeRejected()
	{
		try
		{
			new Brush(4, Brush.Shape.SQUARE);
			throw new AssertionError("ждали исключение");
		} catch (IllegalArgumentException expected)
		{
			// ok
		}
	}

	// ---------------------------- органика ----------------------------

	@Test
	void placeOrganicOnlyOnEmptyCells()
	{
		World world = emptyWorld(20, 20);
		world.generateAdam(); // бот в (10, 10)
		List<Cell> cells = new Brush(3, Brush.Shape.SQUARE).cells(10, 10, 20, 20);
		int placed = WorldEdits.placeOrganic(world, cells);
		assertEquals(8, placed); // центр занят Адамом
		assertEquals(Bot.LV_ALIVE, world.matrix[10][10].alive);
		Bot o = world.matrix[9][9];
		assertNotNull(o);
		assertEquals(Bot.LV_ORGANIC_SINK, o.alive);
		assertEquals(9, o.x);
		assertEquals(9, o.y);
		assertEquals(0, WorldEdits.placeOrganic(world, cells)); // повторно - все занято
	}

	@Test
	void organicSinksAndStopsAtBottom()
	{
		World world = emptyWorld(10, 10);
		WorldEdits.placeOrganic(world, 4, 2);
		world.runHeadless(30);
		assertNull(world.matrix[4][2]);
		Bot o = world.matrix[4][9];
		assertNotNull(o);
		assertEquals(Bot.LV_ORGANIC_HOLD, o.alive); // упёрлась в дно: с T8 лежит
	}

	// ---------------------------- бот ----------------------------

	@Test
	void placeBotWithGenome()
	{
		World world = emptyWorld(20, 20);
		byte[] genome = new byte[Bot.MIND_SIZE];
		for (int i = 0; i < genome.length; i++)
			genome[i] = (byte) (i % 64);
		Bot bot = WorldEdits.placeBot(world, 3, 4, genome);
		assertNotNull(bot);
		assertSame(bot, world.matrix[3][4]);
		assertEquals(3, bot.x);
		assertEquals(4, bot.y);
		assertEquals(Bot.LV_ALIVE, bot.alive);
		assertEquals(WorldEdits.PLACED_BOT_HEALTH, bot.health);
		assertTrue(bot.direction >= 0 && bot.direction < 8);
		assertTrue(java.util.Arrays.equals(genome, bot.mind));
		assertNotNull(bot.mind);
		assertTrue(bot.mind != genome, "геном скопирован, а не разделен");
		assertNull(WorldEdits.placeBot(world, 3, 4, genome), "занятая клетка");
		assertNull(WorldEdits.placeBot(world, -1, 0, genome), "вне мира");
		assertNull(WorldEdits.placeBot(world, 0, 20, genome), "вне мира");
	}

	@Test
	void placedGenomeIsClampedToValidCommands()
	{
		World world = emptyWorld(10, 10);
		byte[] genome = new byte[Bot.MIND_SIZE];
		genome[0] = 100;
		genome[1] = -1;
		Bot bot = WorldEdits.placeBot(world, 1, 1, genome);
		assertEquals(36, bot.mind[0]);
		assertEquals(63, bot.mind[1]);
		world.runHeadless(50); // не падает на неизвестной команде
	}

	@Test
	void placeBotsUsesPresetPerCell()
	{
		World world = emptyWorld(30, 30);
		List<Cell> cells = new Brush(5, Brush.Shape.SQUARE).cells(15, 15, 30, 30);
		assertEquals(25, WorldEdits.placeBots(world, cells, GenomePresets.RANDOM));
		Set<String> genomes = new HashSet<>();
		for (Cell c : cells)
			genomes.add(java.util.Arrays.toString(world.matrix[c.x()][c.y()].mind));
		assertTrue(genomes.size() > 20, "случайные геномы разные");
		// набор может вернуть null (пустой буфер): ничего не ставим
		World other = emptyWorld(10, 10);
		assertEquals(0, WorldEdits.placeBots(other, List.of(new Cell(1, 1)), new GenomeBuffer().asPreset()));
		assertNull(other.matrix[1][1]);
	}

	@Test
	void adamPresetEqualsGenerateAdamGenome()
	{
		World world = emptyWorld(20, 20);
		world.generateAdam();
		assertTrue(java.util.Arrays.equals(world.matrix[10][10].mind, GenomePresets.adam()));
	}

	@Test
	void presetsAreValidAndRunWithoutExceptions()
	{
		for (GenomePreset preset : GenomePresets.builtIn())
		{
			World world = emptyWorld(60, 40);
			WorldEdits.placeBots(world, new Brush(9, Brush.Shape.SQUARE).cells(30, 20, 60, 40), preset);
			assertTrue(world.matrix[30][20] != null);
			world.runHeadless(300);
		}
	}

	@Test
	void predatorEatsOrganicInFront()
	{
		World world = emptyWorld(20, 20);
		Bot predator = WorldEdits.placeBot(world, 10, 10, GenomePresets.predator());
		predator.direction = 5; // вниз; параметр команды 0 = вперед
		WorldEdits.placeOrganic(world, 10, 11);
		int before = predator.health;
		world.runHeadless(1);
		assertNull(world.matrix[10][11], "органика съедена");
		assertTrue(predator.health > before + 50, "энергия выросла: " + predator.health);
	}

	@Test
	void predatorWalksWhenNothingToEat()
	{
		World world = emptyWorld(20, 20);
		Bot predator = WorldEdits.placeBot(world, 10, 5, GenomePresets.predator());
		predator.direction = 5;
		world.runHeadless(3);
		assertTrue(predator.y > 5, "хищник шагнул вниз: y=" + predator.y);
	}

	// ---------------------------- ластик ----------------------------

	@Test
	void eraseRemovesBotsAndOrganic()
	{
		World world = emptyWorld(20, 20);
		WorldEdits.placeBots(world, new Brush(3, Brush.Shape.SQUARE).cells(5, 5, 20, 20), GenomePresets.ADAM);
		WorldEdits.placeOrganic(world, 15, 15);
		assertEquals(9, WorldEdits.erase(world, new Brush(5, Brush.Shape.SQUARE).cells(5, 5, 20, 20)));
		for (int x = 0; x < 20; x++)
			for (int y = 0; y < 20; y++)
				if (x != 15 || y != 15)
					assertNull(world.matrix[x][y]);
		assertNotNull(world.matrix[15][15]);
		assertTrue(WorldEdits.erase(world, 15, 15));
		assertFalse(WorldEdits.erase(world, 15, 15), "уже пусто");
		assertFalse(WorldEdits.erase(world, -3, 4), "вне мира");
	}

	@Test
	void eraseCleansMulticellularLinks()
	{
		World world = emptyWorld(20, 20);
		Bot a = WorldEdits.placeBot(world, 5, 5, GenomePresets.adam());
		Bot b = WorldEdits.placeBot(world, 6, 5, GenomePresets.adam());
		Bot c = WorldEdits.placeBot(world, 7, 5, GenomePresets.adam());
		a.mnext = b;
		b.mprev = a;
		b.mnext = c;
		c.mprev = b;
		assertTrue(WorldEdits.erase(world, 6, 5));
		assertNull(a.mnext);
		assertNull(c.mprev);
		assertNull(b.mprev);
		assertNull(b.mnext);
		assertNull(world.matrix[6][5]);
		world.runHeadless(20); // оставшиеся живут без падений
	}

	// ---------------------------- буфер и копирование ----------------------------

	@Test
	void bufferKeepsACopy()
	{
		GenomeBuffer buffer = new GenomeBuffer();
		assertTrue(buffer.isEmpty());
		assertNull(buffer.get());
		int[] fired = {0};
		buffer.addListener(() -> fired[0]++);
		byte[] genome = GenomePresets.predator();
		buffer.set(genome, "тест");
		genome[0] = 1; // правка исходного массива не должна менять буфер
		assertEquals(28, buffer.get()[0]);
		byte[] out = buffer.get();
		out[0] = 2;
		assertEquals(28, buffer.get()[0], "get() отдает копию");
		assertEquals("тест", buffer.getSource());
		buffer.clear();
		assertTrue(buffer.isEmpty());
		assertEquals(2, fired[0]);
	}

	@Test
	void copyGenomeThenPlaceFromBuffer()
	{
		World world = emptyWorld(20, 20);
		Bot source = WorldEdits.placeBot(world, 2, 2, GenomePresets.predator());
		WorldEdits.placeOrganic(world, 3, 3);
		assertNull(WorldEdits.readGenome(world, 3, 3), "у органики генома нет");
		assertNull(WorldEdits.readGenome(world, 9, 9), "пустая клетка");
		byte[] genome = WorldEdits.readGenome(world, 2, 2);
		assertTrue(java.util.Arrays.equals(source.mind, genome));
		assertTrue(genome != source.mind);

		GenomeBuffer buffer = new GenomeBuffer();
		buffer.set(genome, "бот (2, 2)");
		assertEquals(1, WorldEdits.placeBots(world, List.of(new Cell(12, 12)), buffer.asPreset()));
		assertTrue(java.util.Arrays.equals(source.mind, world.matrix[12][12].mind));
	}

	// ---------------------------- осмотр ----------------------------

	@Test
	void inspectorDecodesGenomeAndAdr()
	{
		World world = emptyWorld(20, 20);
		Bot bot = WorldEdits.placeBot(world, 4, 4, GenomePresets.predator());
		bot.adr = 6;
		BotInfo info = BotInfo.capture(bot);
		assertEquals(4, info.x());
		assertEquals(Bot.LV_ALIVE, info.alive());
		assertEquals(6, info.adr());
		assertEquals(Bot.MIND_SIZE, info.genomeRows().length);
		assertTrue(info.genomeRows()[0].contains("съесть в относительном"), info.genomeRows()[0]);
		assertTrue(info.genomeRows()[6].contains("шаг"), info.genomeRows()[6]);
		assertTrue(info.genomeRows()[25].contains("фотосинтез"), info.genomeRows()[25]);
		assertTrue(info.genomeRows()[2].contains("переход +6"), info.genomeRows()[2]);
		assertTrue(info.genomeRows()[62].contains("сменить направление относительно"), info.genomeRows()[62]);
		assertTrue(info.summary().contains("Команда (adr): 6"), info.summary());
		assertTrue(info.summary().contains("Энергия: " + WorldEdits.PLACED_BOT_HEALTH));
		assertTrue(info.summary().contains("Многоклеточный: нет"));
	}

	@Test
	void inspectorShowsChainAndOrganic()
	{
		World world = emptyWorld(20, 20);
		Bot a = WorldEdits.placeBot(world, 5, 5, GenomePresets.adam());
		Bot b = WorldEdits.placeBot(world, 6, 5, GenomePresets.adam());
		a.mnext = b;
		b.mprev = a;
		assertTrue(BotInfo.capture(a).summary().contains("след. (6, 5)"));
		assertTrue(BotInfo.capture(b).summary().contains("пред. (5, 5)"));

		WorldEdits.placeOrganic(world, 1, 1);
		BotInfo organic = BotInfo.capture(world.matrix[1][1]);
		assertEquals(0, organic.genomeRows().length);
		assertTrue(organic.summary().contains("органика"));
	}

	// ---------------------------- очередь мира ----------------------------

	/** Выполняет правку в потоке мира и ждет ее завершения (правки идут по порядку, затем читатель снимает защелку) */
	private static void editAndWait(World world, Consumer<World> edit)
	{
		CountDownLatch done = new CountDownLatch(1);
		world.enqueue(edit);
		world.enqueueRead(w -> done.countDown());
		try
		{
			assertTrue(done.await(10, TimeUnit.SECONDS), "поток мира не ответил");
		} catch (InterruptedException e)
		{
			throw new AssertionError(e);
		}
	}

	@Test
	void editsThroughQueueWhilePaused()
	{
		World world = emptyWorld(40, 30);
		Queue<Throwable> errors = new ConcurrentLinkedQueue<>();
		List<Cell> cells = new Brush(5, Brush.Shape.CIRCLE).cells(20, 15, 40, 30);
		editAndWait(world, w -> guarded(errors, () -> WorldEdits.placeBots(w, cells, GenomePresets.PREDATOR)));
		editAndWait(world, w -> guarded(errors, () -> WorldEdits.placeOrganic(w, new Brush(9, Brush.Shape.SQUARE).cells(5, 5, 40, 30))));
		int[] count = new int[2];
		editAndWait(world, w -> guarded(errors, () ->
		{
			for (Bot[] column : w.matrix)
				for (Bot b : column)
					if (b != null)
						count[b.alive == Bot.LV_ALIVE ? 0 : 1]++;
		}));
		assertTrue(errors.isEmpty(), errors.toString());
		assertEquals(cells.size(), count[0]);
		assertEquals(81, count[1]);
		editAndWait(world, w -> guarded(errors, () -> WorldEdits.erase(w, new Brush(9, Brush.Shape.SQUARE).cells(20, 15, 40, 30))));
		editAndWait(world, w -> guarded(errors, () -> WorldEdits.erase(w, new Brush(9, Brush.Shape.SQUARE).cells(5, 5, 40, 30))));
		assertTrue(errors.isEmpty(), errors.toString());
		boolean[] empty = {true};
		editAndWait(world, w ->
		{
			for (Bot[] column : w.matrix)
				for (Bot b : column)
					if (b != null)
						empty[0] = false;
		});
		assertTrue(empty[0], "ластик убрал всё");
		world.shutdown();
	}

	@Test
	void editsWhileRunningAtMaxSpeed()
	{
		World world = emptyWorld(80, 50);
		world.generateAdam();
		world.setTargetGenerationsPerSecond(Double.POSITIVE_INFINITY);
		world.resume();
		Queue<Throwable> errors = new ConcurrentLinkedQueue<>();
		Brush brush = new Brush(9, Brush.Shape.CIRCLE);
		for (int i = 0; i < 60; i++)
		{
			int x = 5 + (i * 7) % 70, y = 5 + (i * 3) % 40;
			List<Cell> cells = brush.cells(x, y, world.width, world.height);
			Consumer<World> edit = switch (i % 4)
			{
				case 0 -> w -> WorldEdits.placeBots(w, cells, GenomePresets.PREDATOR);
				case 1 -> w -> WorldEdits.placeOrganic(w, cells);
				case 2 -> w -> WorldEdits.erase(w, cells);
				default -> w -> WorldEdits.placeBots(w, cells, GenomePresets.RANDOM);
			};
			world.enqueue(w -> guarded(errors, () -> edit.accept(w)));
		}
		editAndWait(world, w -> guarded(errors, () -> WorldEdits.readGenome(w, 40, 25)));
		world.pause();
		world.shutdown();
		assertTrue(errors.isEmpty(), errors.toString());
	}

	private static void guarded(Queue<Throwable> errors, Runnable action)
	{
		try
		{
			action.run();
		} catch (Throwable t)
		{
			errors.add(t);
		}
	}
}
