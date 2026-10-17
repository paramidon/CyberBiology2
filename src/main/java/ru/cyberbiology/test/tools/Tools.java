package ru.cyberbiology.test.tools;

import java.awt.Color;
import java.util.List;

import javax.swing.SwingUtilities;

import ru.cyberbiology.test.World;
import ru.cyberbiology.test.tools.Brush.Cell;

/** Набор инструментов: «Осмотр», «Ластик», «Органика», «Бот», «Копировать геном». */
public final class Tools
{
	private Tools()
	{
	}

	/** Осмотр: выбирает клетку; панель осмотра показывает бота и следит за ним. */
	public static final Tool INSPECT = new Tool()
	{
		public String getName() { return "Осмотр"; }
		public String getTooltip() { return "Щелчок по клетке: показать данные и геном бота в панели «Осмотр»"; }
		public boolean usesBrush() { return false; }

		public void apply(ToolContext context, List<Cell> cells)
		{
			Cell c = cells.get(cells.size() - 1);
			context.inspector().select(context.world(), c.x(), c.y());
			context.showInspector();
		}
	};

	/** Ластик: убирает ботов и органику под кистью (связи многоклеточных чистятся). */
	public static final Tool ERASE = new Tool()
	{
		public String getName() { return "Ластик"; }
		public String getTooltip() { return "Стереть ботов и органику под кистью (можно вести мышью)"; }
		public boolean usesBrush() { return true; }
		public Color getPreviewColor() { return new Color(230, 40, 40); }

		public void apply(ToolContext context, List<Cell> cells)
		{
			context.world().enqueue(w -> WorldEdits.erase(w, cells));
		}
	};

	/** Органика: ставит органику на пустые клетки. */
	public static final Tool ORGANIC = new Tool()
	{
		public String getName() { return "Органика"; }
		public String getTooltip() { return "Поставить органику на пустые клетки под кистью"; }
		public boolean usesBrush() { return true; }
		public Color getPreviewColor() { return new Color(110, 110, 110); }

		public void apply(ToolContext context, List<Cell> cells)
		{
			context.world().enqueue(w -> WorldEdits.placeOrganic(w, cells));
		}
	};

	/** Бот: ставит ботов с выбранным геномом на пустые клетки. */
	public static final Tool BOT = new Tool()
	{
		public String getName() { return "Бот"; }
		public String getTooltip() { return "Поставить ботов с выбранным геномом на пустые клетки под кистью"; }
		public boolean usesBrush() { return true; }
		public Color getPreviewColor() { return new Color(30, 170, 60); }

		public void apply(ToolContext context, List<Cell> cells)
		{
			GenomePreset preset = context.preset();
			if (preset == null)
				return;
			if (context.buffer().isEmpty() && preset == context.bufferPreset())
			{
				context.hint("Буфер пуст: выберите «Копировать геном» и щелкните по боту");
				return;
			}
			context.hint("");
			context.world().enqueue(w -> WorldEdits.placeBots(w, cells, preset));
		}
	};

	/** Копировать геном: кладет геном живого бота в буфер и выбирает набор «Из буфера». */
	public static final Tool COPY_GENOME = new Tool()
	{
		public String getName() { return "Копировать геном"; }
		public String getTooltip() { return "Щелчок по боту: скопировать его геном в буфер (потом инструмент «Бот» → «Из буфера»)"; }
		public boolean usesBrush() { return false; }

		public void apply(ToolContext context, List<Cell> cells)
		{
			Cell c = cells.get(cells.size() - 1);
			World world = context.world();
			// геном читаем в потоке мира, в буфер кладем в EDT
			world.enqueueRead(w ->
			{
				byte[] genome = WorldEdits.readGenome(w, c.x(), c.y());
				SwingUtilities.invokeLater(() ->
				{
					if (genome == null)
					{
						context.hint("В клетке " + c.x() + ", " + c.y() + " нет живого бота");
						return;
					}
					context.buffer().set(genome, "бот (" + c.x() + ", " + c.y() + ")");
					context.usePreset(context.bufferPreset());
					context.hint("Геном скопирован из клетки " + c.x() + ", " + c.y());
				});
			});
		}
	};

	/** Все инструменты в порядке показа в панели */
	public static List<Tool> all()
	{
		return List.of(INSPECT, ERASE, ORGANIC, BOT, COPY_GENOME);
	}
}
