package ru.cyberbiology.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Лестница скоростей панели (без окна): ×1..×32 и «Макс», по умолчанию ×16. */
class SpeedLadderTest
{
	@Test
	void ladderValues()
	{
		assertEquals(7, MainWindow.SPEEDS.length);
		double[] expected = {60, 120, 240, 480, 960, 1920, Double.POSITIVE_INFINITY};
		String[] labels = {"×1", "×2", "×4", "×8", "×16", "×32", "Макс"};
		for(int i=0;i<expected.length;i++)
		{
			assertEquals(expected[i], MainWindow.speedGps(i), "gps #" + i);
			assertEquals(labels[i], MainWindow.speedLabel(i), "label #" + i);
		}
	}

	@Test
	void defaultIsX16()
	{
		assertEquals(16, MainWindow.SPEEDS[MainWindow.DEFAULT_SPEED_INDEX]);
		assertEquals(960, MainWindow.speedGps(MainWindow.DEFAULT_SPEED_INDEX));
		assertTrue(MainWindow.speedTooltip(MainWindow.DEFAULT_SPEED_INDEX).contains("как старая стандартная"));
		assertTrue(MainWindow.speedTooltip(MainWindow.SPEEDS.length - 1).contains("как в оригинале"));
	}

	/** «Макс» принимается миром как «без ограничения» */
	@Test
	void maxIsUnlimitedForWorld()
	{
		World world = new World(null, 20, 10, 1L);
		world.setTargetGenerationsPerSecond(MainWindow.speedGps(MainWindow.SPEEDS.length - 1));
		assertEquals(Double.POSITIVE_INFINITY, world.getTargetGenerationsPerSecond());
		world.setTargetGenerationsPerSecond(MainWindow.speedGps(0));
		assertEquals(World.BASE_GPS, world.getTargetGenerationsPerSecond());
	}
}
