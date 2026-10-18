package ru.cyberbiology.test;

/**
 * Простая запись бота (поля прежнего класса {@code Bot}) для файлов: чтение снимков и записей, дамп бенчмарка.
 * В мир попадает через {@link World#setBots(java.util.Collection)}: данные копируются в клетки ({@link Cells}),
 * связи многоклеточного задаются координатами соседей (-1 - нет связи).
 */
public final class BotData
{
	public int adr;
	public int x;
	public int y;
	public int health;
	public int mineral;
	public int alive = Bot.LV_ALIVE;
	public int c_red;
	public int c_green;
	public int c_blue;
	public int direction;
	public int mprevX = -1;
	public int mprevY = -1;
	public int mnextX = -1;
	public int mnextY = -1;
	public final byte[] mind = new byte[Bot.MIND_SIZE];

	/** Запись бота из клетки c (связи - координатами соседей) */
	public static BotData of(Cells s, int c)
	{
		BotData b = new BotData();
		b.adr = s.adr[c];
		b.x = s.xOf(c);
		b.y = s.yOf(c);
		b.health = s.health[c];
		b.mineral = s.mineral[c];
		b.alive = s.alive[c];
		b.c_red = s.red[c];
		b.c_green = s.green[c];
		b.c_blue = s.blue[c];
		b.direction = s.direction[c];
		int p = s.mprev[c];
		int n = s.mnext[c];
		if (p >= 0)
		{
			b.mprevX = s.xOf(p);
			b.mprevY = s.yOf(p);
		}
		if (n >= 0)
		{
			b.mnextX = s.xOf(n);
			b.mnextY = s.yOf(n);
		}
		System.arraycopy(s.mind, c * Bot.MIND_SIZE, b.mind, 0, Bot.MIND_SIZE);
		return b;
	}
}
