package ru.cyberbiology.test.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import ru.cyberbiology.test.Bot;
import ru.cyberbiology.test.prototype.gene.IBotGeneController;

/**
 * Текстовый формат файла с геномом (T12) и подписи ячеек для редактора.
 *
 * <h3>Формат (версия 1), кодировка UTF-8</h3>
 * <pre>
 * # Всё после «#» до конца строки - комментарий (можно в любой строке)
 * CyberBiology genome v1
 * 25 25 25 25 25 25 25 25
 * ... (всего ровно 64 числа)
 * </pre>
 * <ul>
 * <li>Первая непустая строка (без комментария) - заголовок {@value #HEADER}; регистр и повторные пробелы не важны.</li>
 * <li>Дальше - ровно {@value Bot#MIND_SIZE} целых чисел 0..63, разделенных пробелами, табуляцией или запятыми,
 * в любом числе строк. Первое число - ячейка 0 (она выполняется первой). Лишние и недостающие числа - ошибка.</li>
 * <li>Число - это либо команда (см. подписи в редакторе), либо, если у номера нет команды, безусловный переход
 * на N ячеек вперед.</li>
 * <li>Запись ({@link #format}) сама добавляет комментарии: по 8 чисел в строке и номер первой ячейки строки.</li>
 * </ul>
 * Разбор ({@link #parse}) строгий: любую ошибку сообщает {@link GenomeFormatException} с номером строки,
 * мир при этом не трогается.
 */
public final class GenomeText
{
	/** Заголовок файла */
	public static final String HEADER = "CyberBiology genome v1";
	/** Числа в строке при записи */
	private static final int PER_LINE = 8;

	private GenomeText()
	{
	}

	/** Ошибка формата файла генома; текст сообщения - для показа пользователю (по-русски). */
	public static final class GenomeFormatException extends Exception
	{
		private static final long serialVersionUID = 1L;

		public GenomeFormatException(String message)
		{
			super(message);
		}
	}

	// ---------------------------- запись / разбор ----------------------------

	/** Текст файла для генома (ровно 64 значения 0..63). */
	public static String format(byte[] genome)
	{
		validate(genome);
		StringBuilder sb = new StringBuilder();
		sb.append("# Геном CyberBiology: ").append(Bot.MIND_SIZE).append(" чисел 0..63 (команда или переход)\n");
		sb.append(HEADER).append('\n');
		for (int i = 0; i < genome.length; i += PER_LINE)
		{
			for (int j = i; j < i + PER_LINE; j++)
			{
				if (j > i)
					sb.append(' ');
				sb.append(String.format("%2d", genome[j]));
			}
			sb.append("   # ячейки ").append(i).append("..").append(i + PER_LINE - 1).append('\n');
		}
		return sb.toString();
	}

	/** Разбирает текст файла; при любой ошибке бросает {@link GenomeFormatException}. */
	public static byte[] parse(String text) throws GenomeFormatException
	{
		if (text == null)
			throw new GenomeFormatException("Файл пуст.");
		if (text.startsWith("﻿"))
			text = text.substring(1); // BOM
		String[] lines = text.split("\r\n|\r|\n", -1);
		boolean headerSeen = false;
		List<Integer> values = new ArrayList<>();
		for (int n = 0; n < lines.length; n++)
		{
			String line = lines[n];
			int hash = line.indexOf('#');
			if (hash >= 0)
				line = line.substring(0, hash);
			line = line.trim();
			if (line.isEmpty())
				continue;
			int lineNo = n + 1;
			if (!headerSeen)
			{
				if (!line.replaceAll("\\s+", " ").equalsIgnoreCase(HEADER))
					throw new GenomeFormatException("Строка " + lineNo + ": ожидался заголовок «" + HEADER + "», а найдено «" + shorten(line) + "». Это не файл генома.");
				headerSeen = true;
				continue;
			}
			for (String token : line.split("[\\s,;]+"))
			{
				if (token.isEmpty())
					continue;
				int value;
				try
				{
					value = Integer.parseInt(token);
				} catch (NumberFormatException e)
				{
					throw new GenomeFormatException("Строка " + lineNo + ": «" + shorten(token) + "» - не целое число.");
				}
				if (value < 0 || value >= Bot.MIND_SIZE)
					throw new GenomeFormatException("Строка " + lineNo + ": число " + value + " вне диапазона 0.." + (Bot.MIND_SIZE - 1) + ".");
				if (values.size() >= Bot.MIND_SIZE)
					throw new GenomeFormatException("Строка " + lineNo + ": слишком много чисел, нужно ровно " + Bot.MIND_SIZE + ".");
				values.add(value);
			}
		}
		if (!headerSeen)
			throw new GenomeFormatException("Файл пуст: нет заголовка «" + HEADER + "».");
		if (values.size() != Bot.MIND_SIZE)
			throw new GenomeFormatException("Мало чисел: найдено " + values.size() + ", нужно ровно " + Bot.MIND_SIZE + ".");
		byte[] genome = new byte[Bot.MIND_SIZE];
		for (int i = 0; i < genome.length; i++)
			genome[i] = (byte) (int) values.get(i);
		return genome;
	}

	/** Читает и разбирает файл. Ошибки чтения тоже приходят как {@link GenomeFormatException}. */
	public static byte[] load(Path file) throws GenomeFormatException
	{
		String text;
		try
		{
			text = Files.readString(file, StandardCharsets.UTF_8);
		} catch (java.nio.charset.CharacterCodingException e)
		{
			throw new GenomeFormatException("Файл не в кодировке UTF-8: " + file.getFileName());
		} catch (IOException e)
		{
			throw new GenomeFormatException("Не удалось прочитать файл " + file.getFileName() + ": " + e.getMessage());
		}
		return parse(text);
	}

	/** Записывает геном в файл (UTF-8). */
	public static void save(Path file, byte[] genome) throws IOException
	{
		Files.writeString(file, format(genome), StandardCharsets.UTF_8);
	}

	/** Геном годится для записи/правки: ровно 64 значения 0..63 */
	public static void validate(byte[] genome)
	{
		if (genome == null || genome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		for (byte b : genome)
			if (b < 0 || b >= Bot.MIND_SIZE)
				throw new IllegalArgumentException("Значение вне диапазона 0.." + (Bot.MIND_SIZE - 1) + ": " + b);
	}

	/** Копия генома с значениями, приведенными к 0..63 (как делает установка бота) */
	public static byte[] normalized(byte[] genome)
	{
		if (genome == null || genome.length != Bot.MIND_SIZE)
			throw new IllegalArgumentException("Геном должен быть из " + Bot.MIND_SIZE + " байт");
		byte[] copy = new byte[Bot.MIND_SIZE];
		for (int i = 0; i < copy.length; i++)
			copy[i] = (byte) Math.floorMod((int) genome[i], Bot.MIND_SIZE);
		return copy;
	}

	// ---------------------------- подписи ячеек ----------------------------

	/** Есть ли у значения команда (иначе это безусловный переход) */
	public static boolean isCommand(int value)
	{
		return Bot.getGeneController(value) != null;
	}

	/**
	 * Подпись значения: описание команды из {@code getDescription} или «переход +N».
	 * Описания команд не зависят от бота, поэтому спрашиваем без бота.
	 */
	public static String describe(int value)
	{
		IBotGeneController controller = Bot.getGeneController(value);
		if (controller == null)
			return "переход +" + value;
		String text;
		try
		{
			text = controller.getDescription(null, 0);
		} catch (RuntimeException e)
		{
			text = null;
		}
		if (text == null || text.isBlank())
			return "команда " + value;
		return text.trim().replaceAll("\\s+", " ");
	}

	private static String shorten(String s)
	{
		return s.length() <= 40 ? s : s.substring(0, 40) + "…";
	}
}
