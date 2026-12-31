package com.alex.test.ui.screen;

import com.alex.test.Tr;

/**
 * Titles and last thoughts of the days something happened on (docs/features/village-life/2026-12-28-diary-polish-review.md,
 * after the review): "An ordinary day" over the day somebody saved its life reads like a mistake. One wording a line. What
 * each may claim: the sheet in 2026-12-28-honest-diary.md.
 */
final class DiaryEventWords {

    private DiaryEventWords() {}

    /** The title of such a day; null for a moment that has its title elsewhere. */
    static String title(DiaryVoice.Moment moment) {
        return switch (moment) {
            case SAVED -> Tr.s("screen.dynamicvillages.diary.w.title.saved",
                    "Back on my feet\nDown, then up again\nSomebody had my back\nStill here\nA close call\nA hand when I needed it\nI owe somebody one\nUp again, with help");
            case RAID -> Tr.s("screen.dynamicvillages.diary.w.title.raiders",
                    "The day the raiders came\nRaiders, of all things\nRaid day\nRaiders at the door\nThe day the horn blew\nThe wrong kind of visit\nUninvited guests");
            case BORN -> Tr.s("screen.dynamicvillages.diary.w.title.born",
                    "My very first day\nHello, world\nDay one of me\nBrand new\nMe, for the first time\nI'm here!");
            case CAME -> Tr.s("screen.dynamicvillages.diary.w.title.came",
                    "My first day here\nA new start\nNew here\nThe new one is me\nA fresh page\nHello, village\nThe first of many");
            case GREW -> Tr.s("screen.dynamicvillages.diary.w.title.grew",
                    "All grown up\nThe day I grew up\nNo longer small\nA size bigger\nGrown up, just like that\nTaller than before\nA grown-up's first page");
            // The writer's own child is born. Also told on a day of mourning, so nothing louder than this.
            case PARENT -> Tr.s("screen.dynamicvillages.diary.w.title.parent",
                    "Hello, little one\nTen tiny toes\nSmall hands, big news\nSomebody to look after\nOur little one\nA full heart\nThe littlest of us");
            case CHILD_GREW -> Tr.s("screen.dynamicvillages.diary.w.title.child_grew",
                    "My little one, all grown up\nThey grow so fast\nA proud day\nNot so little any more\nWhere did the time go?\nOne more grown-up");
            case HURT -> Tr.s("screen.dynamicvillages.diary.w.title.hurt",
                    "Ouch\nA sore sort of day\nThat hurt\nA day with a bruise\nNot a gentle day\nI've had softer days\nBumps and all");
            case MOVED -> Tr.s("screen.dynamicvillages.diary.w.title.moved",
                    "A new place to sleep\nAnother roof\nNew walls\nMoving day\nA new home\nMy things and I moved");
            case NEW_JOB -> Tr.s("screen.dynamicvillages.diary.w.title.new_job",
                    "A new job\nSomething new to do\nNew work for me\nA beginner again\nA change of work\nNew hands at it");
            default -> null;
        };
    }

    /** The last thought of such a day; null like {@link #title}. */
    static String night(DiaryVoice.Moment moment) {
        return switch (moment) {
            case SAVED -> Tr.s("screen.dynamicvillages.diary.w.night.saved",
                    "I was down, and somebody got me up again. I won't forget that.\nI'm still here. I've never been so glad to write that.\n"
                            + "I owe somebody more than I can fit on this page.\nI keep looking at my feet. They work. Thank you, feet. And thank you, somebody.\n"
                            + "It's good to know that somebody comes when you're down.\nThe ground and I got to know each other. I prefer standing.");
            case RAID -> Tr.s("screen.dynamicvillages.diary.w.night.raiders",
                    "Raiders. I'd hoped never to write that word.\nMy heart is still beating too fast.\nWe're still here. I'll hold on to that.\n"
                            + "I keep listening for the horn.\nI'd like the next day to be boring. Very boring, please.\nI've had enough of raiders for one life.\n"
                            + "If I sleep at all, it'll be with one eye open.");
            case BORN -> Tr.s("screen.dynamicvillages.diary.w.night.born",
                    "So this is the world. It's big.\nEverything is new. Me too.\nI've only just begun. I like it so far.\n"
                            + "Tomorrow there'll be even more world. I can't wait.\nI don't know many words yet. I like \"hello\".");
            case CAME -> Tr.s("screen.dynamicvillages.diary.w.night.came",
                    "A new place, and me in it. I think it'll do.\nI came with a bit of hope. I've still got it.\nI'll need a while to learn all the names.\n"
                            + "I don't know my way around yet. That's half the fun.\nMy first day here. I'd like a second one.\nEverything's new. Even I feel a bit new.\n"
                            + "I hope they'll have me.");
            case GREW -> Tr.s("screen.dynamicvillages.diary.w.night.grew",
                    "I'm grown up. I don't feel very different. A little, maybe.\nGrown up. I'll still jump over puddles when nobody looks.\n"
                            + "I used to look up at everybody. Now I look across.\nI'm one of the big ones now. I'd better find out what they do all day.\n"
                            + "I thought grown-ups knew everything. I'm one now, and I don't.\nI'm big now. My old shoes and I had to say goodbye.");
            case PARENT -> Tr.s("screen.dynamicvillages.diary.w.night.parent",
                    "I've got somebody to look after now. I'll learn.\nOur little one is here. The rest can wait.\n"
                            + "So small, and already the most important one I know.\nI hope I'll be good at this. I'll do my best.\n"
                            + "A little one of ours. I still can't quite believe it.\nI've been told that babies don't sleep much. We'll see.\n"
                            + "I didn't know a heart could hold this much.");
            case CHILD_GREW -> Tr.s("screen.dynamicvillages.diary.w.night.child_grew",
                    "My little one isn't little any more.\nMostly I'm proud. A bit of me wants the small one back.\nThey grow up while you blink. I blinked.\n"
                            + "Grown up already. I'll need a while to believe it.\nI hope I taught them enough. I hope I taught them the right things.");
            case HURT -> Tr.s("screen.dynamicvillages.diary.w.night.hurt",
                    "It still hurts a little. It'll pass.\nI'm in one piece. I checked.\nI'd like a softer day next time.\nI've had gentler days.\n"
                            + "It only hurts when I think about it. So I'll stop thinking about it.\nSore, but still me.");
            case MOVED -> Tr.s("screen.dynamicvillages.diary.w.night.moved",
                    "New walls. We'll get used to each other.\nA different ceiling to look at.\nNew place, same me.\nI'll need a while to know where everything is.\n"
                            + "I've got a new home. I'm still trying the word out.\nAll the corners are new. I'll bump into most of them first.");
            case NEW_JOB -> Tr.s("screen.dynamicvillages.diary.w.night.new_job",
                    "New work. I'll get the hang of it.\nI've got a new job. I say it to myself now and then, to hear how it sounds.\n"
                            + "I was good at the old things. I'll get good at the new ones.\nEverything about my work is new. I like that. Mostly.\n"
                            + "A beginner again. There are worse things to be.\nI wonder what I'll be like at this.");
            default -> null;
        };
    }

    /** One tool of several is missing: the rest of its work goes on. */
    static String oneToolShort() {
        return Tr.s("screen.dynamicvillages.diary.w.t.tool_side",
                "I'm one tool short.\nSome of my work needs a tool I don't have.\nPart of my work has to wait for a tool.\nI did what I could. The rest needs a tool.\n"
                        + "I can do a lot with what I have. Not everything.\nThere's one thing I can't do without the tool for it.\n"
                        + "One tool is missing, and I keep needing just that one.\nFor part of my work I'm one tool short.\nMy hands can do many things. This one needs a tool.");
    }

    /** Nothing to do, on a day it finished some work. */
    static String nothingMore() {
        return Tr.s("screen.dynamicvillages.diary.w.wait.nothing_more",
                "Nothing more to do for now.\nMy work ran out before the day did.\nAll done, for now.\nI looked for more to do. There wasn't any.\n"
                        + "Nothing left to do, so I did just that.\nI've caught up with my work. That feels odd.\nNo more work for the moment. I looked twice.");
    }

    static String workTaken() {
        return Tr.s("screen.dynamicvillages.diary.w.wait.work_taken",
                "The others had all the work in hand, so I let them be.\nThere were enough hands at it without mine.\nThe others had it covered. I stood by.\n"
                        + "Many hands, little work. I kept mine in my pockets.\nThe others were quicker. There was nothing left for me to do.\n"
                        + "I wasn't needed for a while. The others had it.\nNothing for me to do that somebody else hadn't got hold of already.");
    }

    static String noMerchant() {
        return Tr.s("screen.dynamicvillages.diary.w.wait.no_merchant",
                "No merchant to trade with right now. I kept the goods ready.\nNo merchant about. The goods and I waited.\nI've got things to sell and nobody to sell them to.\n"
                        + "No merchant in sight. I've counted the goods twice.\nThe goods are ready. The merchant isn't here.\n"
                        + "I practised my best price on the wall. No merchant so far.\nI kept an eye out for a merchant. None so far.");
    }
}
