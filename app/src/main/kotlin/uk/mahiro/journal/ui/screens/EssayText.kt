package uk.mahiro.journal.ui.screens

/* "A Borrowed Spring" (pages/Essay.tsx), as data: its paragraphs are the
   site's own English, and tr() finds each one's 正體 and 简体 telling. */

class EssaySeason(val heading: String, val picture: String? = null, val alt: String? = null, val paragraphs: List<String>)

class EssayText(val title: String, val picture: String, val alt: String, val opening: List<String>, val seasons: List<EssaySeason>, val closing: List<String>)

val BORROWED_SPRING = EssayText(
    title = "A Borrowed Spring",
    picture = "rain",
    alt = "A girl crouches under an umbrella in the rain and reaches for a small yellow flower growing from a stone wall, a calico cat beside her.",
    opening = listOf(
        "No hand reaches out for no reason. Some reach from curiosity, some from pain, and most because they are tired: of school, of work, of home, of a mind that will not go quiet. To want the world gentle for a while is nothing to be ashamed of. The wish is as old as we are. Wherever there have been people there has been wine, and smoke, and a leaf somebody chewed.",
        "The world has two ways of speaking about those who use. One says fallen. The other says free. Both are spoken loudly, and neither has ever once looked at you.",
        "Here there is no judging and no praising, only the four seasons. One dose is already a small year: the wind rises, the blossom opens, the cicadas sing, the leaves come down. All that a year holds, a single session holds too.",
    ),
    seasons = listOf(
        EssaySeason(
            heading = "Spring wind",
            paragraphs = listOf(
                "A substance comes to a person like a spring wind out of season. Outside the window it is still deep winter, and all at once you are warm.",
                "When that wind first finds someone long tired, a sentence rises in them: so it need not be this heavy. The sentence does not lie, and it matters. It tells you the weight was never a law of nature.",
                "But the warmth is not the substance’s to give. It makes nothing. It only pushes open a window in you, and lends you your own spring ahead of its time. The lender is not the drug. It is you, tomorrow.",
                "So there are two things to keep together. The gentleness was yours all along. And what is borrowed is returned.",
                "And wind has its way: it will not be held. Close your fist, and your palm is empty. Open your hand, and it runs between your fingers. Whoever would keep the spring wind is the first to lose it.",
            ),
        ),
        EssaySeason(
            heading = "Cherry blossom",
            paragraphs = listOf(
                "The cherry flowers for a few days in the year, and no one has ever called it a waste. No flower stays red a hundred days. Its beauty is not lessened by its brevity. It is made of it.",
                "Those who go to see the blossom know how to choose: the day, the place, the company. A day when it is raining hard inside you is no day for blossom.",
                "The fault was never in loving the flower. The fault is in asking a tree to bloom every week. The oftener it blooms, the paler the bloom. A forced season leaves the tree no strength for leaves, and in the end none for flowers either: only the forcing remains. By then the hand reaches out not to see the blossom, only to stop the ache.",
                "The days without flowers are not days lost. It is in them that the blossom is made: in sleep, at the table, in an afternoon with the sun on you.",
                "When the petals begin to fall, do not shake the tree. Let the blossom be a blossom. Look, and let it fall.",
            ),
        ),
        EssaySeason(
            heading = "Cicada song",
            paragraphs = listOf(
                "Zhuangzi wrote of the cicada that knows neither spring nor autumn. The summer cicada knows only now, and so does anyone inside an effect: no yesterday, no tomorrow, only the brightness in front of them. For one whose yesterday and tomorrow both weigh too much, to have only now is rest. That is its gift, and its danger.",
                "In Chinese the cicada’s name sounds like “I know”, and it cries it all summer. It does not know. Whoever has only now cannot count: how much has gone in, how long ago, whether there is room for more. The self of that hour has no answer. So the counting is done before summer comes, and the deciding is left to the sober self.",
                "And someone must remember autumn on the cicada’s behalf. To write down what was taken, how much, and at what hour, is the sober self keeping watch over the self who has only now.",
                "A cicada waits long years in the earth for one summer. It is no wonder that those who stayed longest in the dark sing loudest when they rise.",
                "But no cicada sings alone; the whole tree is the sound of the others. Do not sing alone. An old poem says that in a high wind a voice is easily drowned. So when you hear that someone has suddenly gone quiet, go and look.",
            ),
        ),
        EssaySeason(
            heading = "Autumn leaves",
            picture = "autumn",
            alt = "A girl rests with her eyes closed on a bench under autumn maples, a fallen leaf in each hand.",
            paragraphs = listOf(
                "When the effect fades, it is a leaf going home to the root. This is not punishment. It is the tree weighing, honestly, how much it can bear. A tree lets go of its leaves not because it is dying, but to come through the winter.",
                "Laozi wrote: the ten thousand things flourish, and each returns to its root; to return to the root is called stillness. After the flourishing you come back to yourself, to this body that is still breathing. That stretch of the road is not called falling. It is called going home.",
                "Letting go is a skill the tree has earned. To know how to stop is harder than to know how to begin, and it matters more. The old books call it knowing when to stop: who knows it meets no danger, and can long endure.",
                "The grey of the day after is weather. It is not a verdict on you. On that day pass no judgment on your life, and decide nothing large. Drink water, eat, sleep, find someone to talk to.",
                "The darkest thought of that day is mostly the sound of leaves coming down, not your own voice. It comes suddenly, and as suddenly it goes. Wait for it to pass, and do not wait alone.",
                "And nothing that falls is wasted. Gong Zizhen wrote that fallen petals are not heartless things: they turn to spring soil, and shelter the flowers. So do leaves. The notes left by those who went ahead, the doses they got wrong, the words they did not finish: we gather them up, one by one, and lay them down as ground for whoever comes after.",
                "Your own worst time is the same. Write it down, and it is no longer only a wound. It is also a map.",
            ),
        ),
    ),
    closing = listOf(
        "Using is not a sin, and it is not a cure. It is weather, and you are the tree.",
        "Wind can sway a tree and loosen it. It cannot grow its roots. The roots are elsewhere: a night of good sleep, a hot meal, a few people who know your name, one thing you still want to do tomorrow.",
        "Less, further apart, with someone beside you. These rules are not there to spoil anything. They are there so that when the next wind comes, you are still standing here.",
        "Some of us have already become wind. They are in every spring wind since.",
        "May we all last long. When the spring wind rises again, may you still be here.",
    ),
)
