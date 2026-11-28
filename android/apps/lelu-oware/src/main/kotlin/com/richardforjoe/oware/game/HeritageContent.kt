package com.richardforjoe.oware.game

import com.richardforjoe.oware.engine.RuleSet

/**
 * The rules and the story of the game, as plain words for a screen to lay out. Honest about what
 * is tradition versus fact (every claim here is logged in docs/CULTURE_SOURCES.md).
 *
 * The words of `HeritageView.swift`, copied exactly and in the same order. Nothing here may be
 * reworded on its own: change the iOS text first, then copy it. `WordsMatchIosTest` fails if the
 * two drift apart.
 */
object HeritageContent {
    /** The two pages of the screen; `rawValue` is the word on the tab. */
    enum class Tab(val rawValue: String) {
        Rules("Rules"),
        Heritage("Heritage"),
    }

    /** One piece of a page, top to bottom. The names are those of the helpers in `HeritageView`. */
    sealed interface Block {
        val text: String

        /** A page or section title. */
        data class Heading(override val text: String) : Block

        /** A smaller title within a section. */
        data class Sub(override val text: String) : Block

        /** A paragraph. */
        data class Para(override val text: String) : Block

        /** A quiet line: an aside or a source note. */
        data class Note(override val text: String) : Block

        /** A picture; `text` is what a screen reader says for it. */
        data class Picture(val name: String, override val text: String) : Block
    }

    /** The rules chosen in Settings come first, in full; the other set follows. */
    fun rules(variant: RuleSet.Variant): List<Block> =
        if (variant == RuleSet.Variant.NamNam) namNamRules(first = true) + abapaRules(first = false)
        else abapaRules(first = true) + namNamRules(first = false)

    fun namNamRules(first: Boolean): List<Block> = buildList {
        if (first) {
            add(Block.Heading("How to play"))
            add(Block.Note("Nam-Nam, the rules this app is set to. Change them in Settings."))
        } else {
            add(Block.Heading("Nam-Nam"))
        }
        add(Block.Para("Nam-Nam, \"to roam\" in Twi, is the game most Ghanaian children learn first. It is played on two rows of six houses with 48 seeds, four in each house. You start with the six houses on your side."))
        add(Block.Sub("Sowing and roaming"))
        add(Block.Para("On your turn, pick up all the seeds in one of your houses and drop them one by one into the following houses, moving anticlockwise. If your last seed lands in a house that already holds seeds, scoop them all up and keep sowing. Your turn ends when the last seed lands in an empty house."))
        add(Block.Sub("Making four"))
        add(Block.Para("Any house on your side that reaches four seeds is yours at once, whoever's seed made it four. A house on the other player's side is yours only when your last seed makes it four; if a passing seed makes it four, it goes to them."))
        add(Block.Sub("Feeding"))
        add(Block.Para("If the other player has no seeds, you must give them some if any move can. If they are left empty after your move, you play again to feed them. If nobody can be fed, each player keeps the seeds on their own side and the round ends."))
        add(Block.Sub("The last four"))
        add(Block.Para("When a capture leaves just four seeds on the board, the player who made it takes those too, and the round ends."))
        add(Block.Sub("Rounds and houses"))
        add(Block.Para("After each round, every four seeds you won fill one of your houses for the next round, so your houses depend only on that round's seeds. To gain a house you must win more seeds than your houses already hold: with 10 houses (40 seeds) you need 41 or more, and winning 40 keeps you at 10. Winning the round by less can still cost you houses. A spare house goes to whoever won more seeds that round. Rings on the board show houses held across the row."))
        add(Block.Sub("Winning"))
        add(Block.Para("The game ends when one player holds all twelve houses. If it runs for twenty rounds, whoever holds more houses wins."))
    }

    fun abapaRules(first: Boolean): List<Block> = buildList {
        if (first) {
            add(Block.Heading("How to play"))
            add(Block.Note("Abapa, the rules this app is set to. Change them in Settings."))
        } else {
            add(Block.Heading("Abapa"))
            add(Block.Note("The tournament rules, used in adult and competition play. Choose them in Settings."))
        }
        add(Block.Para("Oware is played on two rows of six houses with 48 seeds, four in each house. You own the row nearest you. The aim is to capture more seeds than the other player: 25 wins, 24 each is a draw."))
        add(Block.Sub("Sowing"))
        add(Block.Para("On your turn, pick up all the seeds in one of your houses and drop them one by one into the following houses, moving anticlockwise: along your own row away from your store, then back along the other player's row (on a phone held upright the rows stand as columns). Never sow into the stores, and if a house holds 12 or more seeds, skip the house you started from on each lap so it always ends empty."))
        add(Block.Sub("Capturing"))
        add(Block.Para("If your last seed lands in the other player's row and brings that house to exactly two or three seeds, you capture them. Then look at the house before it: if it also holds two or three, capture that too, and keep going backwards until you reach a house that does not, or the end of the row. You never capture in your own row."))
        add(Block.Sub("Leave them something"))
        add(Block.Para("A move that would capture every seed on the other side is allowed, but the capture is forfeited: the seeds stay. And if the other row is empty at the start of your turn, you must play a move that gives them seeds if you can. If no move can, you keep the seeds on your side and the game ends."))
        add(Block.Sub("Ending"))
        add(Block.Para("The game ends when someone has 25 seeds, when the board is empty, when a player cannot be fed, or when the position keeps repeating, in which case each player keeps the seeds on their own side."))
        add(Block.Note("The app's settings also offer the other common grand-slam conventions."))
    }

    val heritage: List<Block> = listOf(
        Block.Heading("Ɔware"),
        Block.Picture(name = "hero", text = "A carved oware board with nickernut seeds"),
        Block.Para("Oware is the national game of the Asante and Bono peoples of Ghana, and it is played under many names across West Africa and the Caribbean: awale in Côte d'Ivoire, ayo among the Yoruba, warri in Antigua, adji among the Ewe and awele among the Ga."),
        Block.Sub("The name"),
        Block.Para("In Twi, ware means to marry. It is said that a man and a woman once played so endlessly that they married so they could keep playing. Another tradition credits the Asantehene Opoku Ware I, who ruled in the early eighteenth century, with sitting quarrelling couples down to play until they were reconciled."),
        Block.Sub("The board"),
        Block.Para("Carvers in Ahwiaa, near Kumasi, shape boards from a single block of osese wood with an adze, knives and gouges, then stain them with red and black dye and finish them with wax. Many boards fold on hinges and carry the seeds inside, with an Adinkra symbol or an elephant carved on the lid. The seeds are oware aba, the grey, glossy nickernuts of the bonduc shrub."),
        Block.Sub("Playing together"),
        Block.Para("Oware is famously social. Onlookers are expected to advise, argue and laugh, and the game has long been used to teach counting and foresight to children. In this app, Nana is that voice at your shoulder."),
        Block.Sub("Words you will see"),
        Block.Para("Akwaaba: welcome. Medaase: thank you. Ayekoo: well done. Nana: an elder, a title of respect."),

        Block.Heading("Nam-Nam"),
        Block.Para("Nam-nam is a Twi word (the language of the Akan peoples of Ghana) meaning \"to roam\", which describes the way the seeds keep travelling round the board in this version of the game. It is played all along the West African coast and in the Caribbean under many names: Jerin-Jerin among the Yoruba of Nigeria, Round and Round in Antigua. It is often the first version children learn, before the stricter tournament game, Abapa."),
        Block.Note("Where this app says 'it is said', it means tradition rather than documented history. Sources are listed in the project's cultural sources log. The artwork — board, seeds, icons, medallions and scenes — was generated with AI tools (Canva, Adobe Firefly, ChatGPT) and adapted for this app."),
    )

    /**
     * An Adinkra symbol the app draws, what it stands for and the one thing it is used for.
     * A symbol is never decoration: it is used only where its meaning fits.
     */
    data class AdinkraSymbol(
        val name: String,
        /** In the words of `AdinkraIcons.swift`; sources are in docs/CULTURE_SOURCES.md. */
        val meaning: String,
        /** The button it marks (its spoken label on iOS), or null if no screen uses it yet. */
        val usedFor: String?,
    )

    /**
     * The glyphs of `AdinkraIcons.swift`. The Heritage screen itself shows none of them: on iOS
     * they are the Undo and Hint buttons of the game screen, and Adinkrahene is drawn but not
     * yet used.
     */
    val adinkra: List<AdinkraSymbol> = listOf(
        AdinkraSymbol(
            name = "Sankofa",
            meaning = "Sankofa, the bird that turns its head to fetch the egg from its back: \"go back and take it\" — learning from the past.",
            usedFor = "Undo",
        ),
        AdinkraSymbol(
            name = "Nyansapo",
            meaning = "Nyansapo, the wisdom knot: a strand looping out at each corner of a small square. Wisdom, ingenuity, patience.",
            usedFor = "Hint",
        ),
        AdinkraSymbol(
            name = "Adinkrahene",
            meaning = "Adinkrahene, three concentric circles: greatness, leadership, the chief of the symbols.",
            usedFor = null,
        ),
    )
}
