package ru.cyberbiology.test.gene;

import ru.cyberbiology.test.World;
import ru.cyberbiology.test.WorldParams;
import ru.cyberbiology.test.prototype.IBot;
import ru.cyberbiology.test.prototype.gene.ABotGeneController;

/********************************************************************
//............... минералы прибавляются? ............................
            if (command == 45) {  // если глубина больше половины, то он начинает накапливать минералы
                if (y > (World.simulation.height / 2)) {
                    botIndirectIncCmdAddress(this, 1);
                } else {
                    botIndirectIncCmdAddress(this, 2);
                }
            }

 * @author Nickolay
 *
 */
public class GeneIsMineralGrow extends ABotGeneController
{

	@Override
	public boolean onGene(IBot bot)
	{
        // граница - 1-я зона минералов из параметров мира (по умолчанию 1/2 высоты, как раньше)
        WorldParams p = ((World) bot.getWorld()).getParams();
        if (bot.getY() > (bot.getWorld().getHeight() / p.mineralBand1Den * p.mineralBand1Num)) {
            bot.indirectIncCmdAddress(1);
        } else {
            bot.indirectIncCmdAddress(2);
        }
        return false;
	}
	@Override
	public String getDescription(IBot bot, int i)
	{
		return "минералы прибавляются?";
	}
}
