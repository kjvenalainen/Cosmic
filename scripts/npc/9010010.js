/* Cassandra: Explorer job switching in Sleepywood. */
var rules = Java.type('client.ExplorerJobSwitch');
var branches = [
    [110, 'Fighter', ['Fighter', 'Crusader', 'Hero']],
    [120, 'Page', ['Page', 'White Knight', 'Paladin']],
    [130, 'Spearman', ['Spearman', 'Dragon Knight', 'Dark Knight']],
    [210, 'Fire/Poison Wizard', ['Fire/Poison Wizard', 'Fire/Poison Mage', 'Fire/Poison Arch Mage']],
    [220, 'Ice/Lightning Wizard', ['Ice/Lightning Wizard', 'Ice/Lightning Mage', 'Ice/Lightning Arch Mage']],
    [230, 'Cleric', ['Cleric', 'Priest', 'Bishop']],
    [310, 'Bowman (Hunter)', ['Hunter', 'Ranger', 'Bowmaster']],
    [320, 'Bowman (Crossbowman)', ['Crossbowman', 'Sniper', 'Marksman']],
    [410, 'Assassin', ['Assassin', 'Hermit', 'Night Lord']],
    [420, 'Bandit', ['Bandit', 'Chief Bandit', 'Shadower']],
    [510, 'Brawler', ['Brawler', 'Marauder', 'Buccaneer']],
    [520, 'Gunslinger', ['Gunslinger', 'Outlaw', 'Corsair']]
];
var status = 0;
var selected = -1;

function start() {
    if (cm.getMapId() != 105040300) {
        cm.sendDefault();
        cm.dispose();
    } else if (cm.getLevel() < 30 || rules.stage(cm.getPlayer().getJob()) == 0) {
        cm.sendOk('Your future is not yet certain. Come back after you have gained more experience.');
        cm.dispose();
    } else {
        cm.sendYesNo('Let me read your future. I see you as a different job. Would you like me to make your future come true?');
    }
}

function action(mode, type, selection) {
    if (mode != 1) {
        cm.dispose();
        return;
    }
    if (status == 0) {
        var menu = 'Which future would you like?\r\n';
        for (var i = 0; i < branches.length; i++) {
            menu += '#L' + i + '#Switch Job: ' + branches[i][1] + '#l\r\n';
        }
        cm.sendSimple(menu);
        status = 1;
    } else if (status == 1) {
        if (selection < 0 || selection >= branches.length) {
            cm.dispose();
            return;
        }
        selected = selection;
        var stage = rules.stage(cm.getPlayer().getJob());
        var target = rules.target(branches[selected][0], stage);
        if (target == null) {
            cm.sendOk('Your future is not yet certain. Come back after you have gained more experience.');
            cm.dispose();
            return;
        }
        var cost = rules.cost(stage);
        cm.sendYesNo('Switch to #b' + branches[selected][2][stage - 2] + '#k for #r' +
            (cost == 500000 ? '500,000' : cost == 1000000 ? '1,000,000' : '5,000,000') +
            ' mesos#k? Your AP and job SP will be reset for you to allocate again.');
        status = 2;
    } else {
        if (cm.getPlayer().switchExplorerJob(branches[selected][0])) {
            cm.sendOk('Your future has changed. Please allocate your AP and SP.');
        } else {
            cm.sendOk('I could not change your future. Please make sure you meet the requirements and have enough mesos.');
        }
        cm.dispose();
    }
}
