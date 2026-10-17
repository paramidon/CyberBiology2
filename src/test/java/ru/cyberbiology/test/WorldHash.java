package ru.cyberbiology.test;

/**
 * Хеш состояния мира для тестов и бенчмарка.
 * Учитывает каждую занятую клетку: позицию, состояние (alive), здоровье, минералы,
 * геном, указатель команды, направление, цвет и признак связей многоклеточного.
 * Пустые клетки не вносят вклад, но позиция занятых клеток входит в хеш.
 */
final class WorldHash
{
	private static final long PRIME = 0x100000001b3L; // FNV-1a, 64 бита

	private WorldHash()
	{
	}

	static long of(World world)
	{
		long h = 0xcbf29ce484222325L;
		for (int y = 0; y < world.height; y++)
		{
			for (int x = 0; x < world.width; x++)
			{
				Bot b = world.matrix[x][y];
				if (b == null)
					continue;
				h = mix(h, x);
				h = mix(h, y);
				// лежащая органика (T8) хешируется как тонущая: это лишь признак "можно не обсчитывать", на ход мира он не влияет
				h = mix(h, b.alive == Bot.LV_ORGANIC_HOLD ? Bot.LV_ORGANIC_SINK : b.alive);
				h = mix(h, b.health);
				h = mix(h, b.mineral);
				h = mix(h, b.adr);
				h = mix(h, b.direction);
				h = mix(h, b.c_red);
				h = mix(h, b.c_green);
				h = mix(h, b.c_blue);
				h = mix(h, (b.mprev != null ? 1 : 0) | (b.mnext != null ? 2 : 0));
				for (byte g : b.mind)
					h = mix(h, g);
			}
		}
		return h;
	}

	private static long mix(long h, int v)
	{
		for (int i = 0; i < 4; i++)
		{
			h ^= (v >>> (8 * i)) & 0xFF;
			h *= PRIME;
		}
		return h;
	}
}
