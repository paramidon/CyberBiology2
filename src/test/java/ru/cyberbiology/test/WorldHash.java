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
		Cells s = world.cells;
		for (int y = 0; y < world.height; y++)
		{
			for (int x = 0; x < world.width; x++)
			{
				int c = s.index(x, y);
				int alive = s.alive[c];
				if (alive == 0)
					continue;
				h = mix(h, x);
				h = mix(h, y);
				// лежащая органика (T8) хешируется как тонущая: это лишь признак "можно не обсчитывать", на ход мира он не влияет
				h = mix(h, alive == Bot.LV_ORGANIC_HOLD ? Bot.LV_ORGANIC_SINK : alive);
				h = mix(h, s.health[c]);
				h = mix(h, s.mineral[c]);
				h = mix(h, s.adr[c]);
				h = mix(h, s.direction[c]);
				h = mix(h, s.red[c]);
				h = mix(h, s.green[c]);
				h = mix(h, s.blue[c]);
				h = mix(h, (s.mprev[c] >= 0 ? 1 : 0) | (s.mnext[c] >= 0 ? 2 : 0));
				for (int i = 0; i < Bot.MIND_SIZE; i++)
					h = mix(h, s.mind[c * Bot.MIND_SIZE + i]);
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
