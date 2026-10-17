package ru.cyberbiology.test.tools;

import java.awt.Color;
import java.util.List;

import ru.cyberbiology.test.tools.Brush.Cell;

/**
 * Инструмент редактирования. {@link #apply} вызывается в EDT на нажатие и на каждое движение мыши с нажатой кнопкой;
 * мир инструмент меняет только через {@code world.enqueue(...)}, а читает через {@code world.enqueueRead(...)}.
 */
public interface Tool
{
	/** Название на кнопке */
	String getName();

	/** Подсказка кнопки */
	String getTooltip();

	/** true - инструмент закрашивает клетки кистью; false - работает с одной клеткой под курсором */
	boolean usesBrush();

	/** Цвет следа кисти под курсором; {@code null} - след не рисовать */
	default Color getPreviewColor()
	{
		return null;
	}

	/**
	 * Применить к клеткам (уже внутри мира, не пустой список; для инструментов без кисти ровно одна клетка).
	 * При протягивании мыши клетки приходят порциями - по отрезку между двумя событиями мыши.
	 */
	void apply(ToolContext context, List<Cell> cells);
}
