/*
 This file is part of the OdinMS Maple Story Server
 Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
 Matthias Butz <matze@odinms.de>
 Jan Christian Meyer <vimes@odinms.de>

 This program is free software: you can redistribute it and/or modify
 it under the terms of the GNU Affero General Public License as
 published by the Free Software Foundation version 3 as published by
 the Free Software Foundation. You may not use, modify or distribute
 this program under any other version of the GNU Affero General Public
 License.

 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; without even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License
 along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package server.quest.actions;

import client.Character;
import config.YamlConfig;
import constants.game.ExpTable;
import provider.Data;
import provider.DataTool;
import server.quest.Quest;
import server.quest.QuestActionType;

/**
 * @author Tyler (Twdtwd)
 */
public class ExpAction extends AbstractQuestAction {
    int exp;

    public ExpAction(Quest quest, Data data) {
        super(QuestActionType.EXP, quest);
        processData(data);
    }


    @Override
    public void processData(Data data) {
        exp = DataTool.getInt(data);
    }

    @Override
    public void run(Character chr, Integer extSelection) {
        runAction(chr, exp, Quest.getInstance(questID));
    }

    public static void runAction(Character chr, int gain, Quest quest) {
        int rate = YamlConfig.config.server.USE_QUEST_RATE ? chr.getQuestExpRate() : chr.getExpRate();
        double multiplier = chr.hasNoviceExpRate() || !YamlConfig.config.server.USE_SOURCE_LEVEL_EXP_SCALING
                ? 1 : ExpTable.getSourceExpMultiplier(chr.getLevel(), quest.getMinimumLevel());
        long scaledGain = (long) gain * rate;
        // Clamp before the final multiplication to avoid overflowing the EXP award.
        double award = (double) scaledGain * multiplier;
        int roundedAward = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, award));
        chr.gainExp(award > 0 ? Math.max(1, roundedAward) : roundedAward, true, true);
    }
}
