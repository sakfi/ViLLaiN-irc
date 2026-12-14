package com.villain.mirc.core.formatting

import androidx.compose.runtime.Immutable

enum class VColorsEmotionPack(val label: String) {
    CLASSIC("Classic IRC"),
    BDCHAT("BDCHAT / Banglish"),
}

@Immutable
data class VColorsEmotionEntry(
    val trigger: String,
    val expansion: String,
    val pack: VColorsEmotionPack,
)

/**
 * Exact 80 unique emotion and BDCHAT shortcut expansions ported verbatim from
 * `alias emotion` in `docs/reference/V-Colors.mrc` (duplicate `bbs` removed, `k0` smiley
 * repetition capped for safe IRC line limits).
 */
object VColorsEmotions {
    val classicEntries: List<VColorsEmotionEntry> = listOf(
        VColorsEmotionEntry("wc", "\u0002\u001FW\u001F\u0002elCome", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("wb", "\u0002\u001FW\u001F\u0002elCome \u0002\u001FB\u001F\u0002ack \u0002\u001FW\u001F\u0002elCome \u0002\u001FB\u001F\u0002ack \u0002\u001FW\u001F\u0002elCome \u0002\u001FB\u001F\u0002ack", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("asw", "\u001F\u0002A\u001F\u0002s\u001F\u0002S\u001F\u0002alam \u001F\u0002W\u001F\u0002a-\u001F\u0002A\u001F\u0002aliku\u001F\u0002M\u0002\u001F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("ws", "\u0002\u001FW\u001F\u0002alaikum \u0002\u001FS\u001F\u0002alam", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("bye", "\u0002\u001FB\u0002y\u001Fe \u001F\u0002B\u0002y\u001Fe", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("thx", "\u0002\u001FT\u001F\u0002hanks", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("ty", "\u0002\u001FT\u001F\u0002hanK \u0002\u001FY\u001F\u0002oU", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("tc", "\u0002\u001FT\u001F\u0002aKe \u0002\u001FC\u001F\u0002aRe", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("brb", "\u0002\u00DF\u0002\u00EA \u0002R\u0002\u000314\u00EFgh\u00034t \u0002\u00DF\u0002\u00E5cK", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("bbs", "\u000314,1 \u001F\u0002_ \u001F\u0002Be \u000315b\u00030\u001FaC\u001F\u000315k so\u000314oN\u001F\u0002 _\u001F\u0002 \u0003", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("gtg", "\u001F\u0002G\u0002ot \u0002T\u0002o \u0002G\u001F\u0002o", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("np", "\u00034N\u000314\u001Fo\u001F \u0002\u00034P\u0002roBle\u000314mo\u000315s\u000314Ss", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("ok", "\u00031\u0002O\u0002\u00030,1\u001FK\u001F\u00031,0_\u001F_\u001F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("nm", "no\u0002T\u0002 mu\u0002C\u0002h..", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("btw", "\u00034,0\u0002B\u0002\u00030,4Y T\u00034,0\u0002H\u0002\u00030,4E W\u00034,0\u0002AY\u0002\u0003", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("asl", "\u00031\u001F\u0002_\u0002 \u00030,1A\u0003\u001F \u00030,1\u001Fs\u001F\u0003 \u00030,1\u001FL\u0003 \u0002_\u0002\u001F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("ppl", "\u0002\u001FP\u001F\u0002e\u0002o\u0002p\u0002l\u0002e\u001Fz\u0002z\u0002\u001F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("wu", "\u0002\u001F\u0002W\u0002\u0002\u001F\u00034as\u0002\u000314S\u0002 u\u001FP\u001F\u0002\u00034p\u0002\u001F\u00030P\u001F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("lol", "\u00031,1 \u000314\u0002\u001F_\u0002 L\u001F\u000315oo\u00030O\u000315oo\u000314\u001FL \u0002_\u0002\u001F \u0003", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("lmao", "\u001F\u0002L\u0002au\u001Fghing \u0002M\u0002y \u001F\u0002A\u0002S\u001Fs \u001F\u0002o\u0002f\u001Ff", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("rofl", "\u0002\u001FR\u0002\u001Folling \u0002\u001FO\u0002\u001Fn \u0002\u001FT\u0002\u001Fhe \u0002\u001FF\u0002\u001Floor \u0002\u001FL\u0002\u001Faughing", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("haha", "\u00034H\u00035\u00E1 \u00034H\u00035\u00E0H\u00AA \u00034H\u00035\u00E1H\u00AA \u00034H\u00035\u00E0H\u00AA \u00034H\u00035\u00E1H\u00AA \u00034H\u00035\u00E1H\u00AA \u00034H\u00035\u00E0H\u00AA \u00034H\u00035\u00E1H\u00AA \u00034H\u00035\u00E0H\u00AA", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("hehe", "\u00039H\u00033\u00E8\u00E8 \u00039H\u00033\u00E8\u00E8h \u00039H\u00033\u00E8\u00E8h \u00039H\u00033\u00E8\u00E8h \u00039H\u00033\u00E8\u00E8", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("hoho", "\u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u00F0 \u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u000315\u0002h\u0002 \u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u000315\u0002h\u0002 \u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u000315\u0002h\u0002 \u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u000315\u0002h\u0002 \u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u000315\u0002h\u0002 \u00030\u0002H\u0002\u000314\u001F\u00F0\u001F\u00F0", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("wow", "\u00034,0 \u00031,1 \u000314\u0002\u001F_\u0002 W\u001F\u000315oo\u00030O\u000315oo\u000314\u001FW \u0002_\u0002\u001F \u0003 \u0003\u00031,0 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u000F \u0003 \u0003 \u0003 \u0003 \u0003 \u0003 \u000F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("hmm", "\u00034H\u00035mmmm\u000314\u0002\u001F[\u001F\u0002\u00034M\u000314\u0002\u001F]\u001F\u0002\u00035mmmm\u00034M", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("omg", "\u000314,1 \u001F_ O\u001F\u000315h\u00030\u0002\u0002 MY \u0002G\u0002\u000315o\u001F\u000314D _\u001F \u000F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("wtf", "\u001F\u001F\u00031,1\u000314 \u001F_ w\u001F\u000315ha\u00030\u0002T\u0002 t\u001FH\u001Fe \u0002F\u0002\u000315iS\u001F\u000314h _\u001F", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("a1", "\u000315As\u000311T\u000315a\u00034--\u00033L\u000310a\u00034--\u000315Vis\u000311T\u000315a", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry(":p", ":\u00FE", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry(":D", "\u0002:\u0002-D", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("??", "\u0002\u00BF\u0002\u001F?\u001F\u0002\u00BF\u0002\u001F?\u001F\u0002\u00BF\u0002", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("lala", "\u0002l\u0002a\u00BA\u00A4\u0002\u00B0\u00B4\u0002 \u0002l\u0002\u1EA4\u00B0\u00B4 l\u0002\u00E1\u0002\u00BA\u00A4\u00B0\u00B4 l\u00E1\u00BA\u0002\u00A4\u0002\u00B0\u00B4 l\u00E1\u0002\u00BA\u0002\u00A4\u00B0\u00B4 \u0002l\u0002\u1EA4\u00B0\u00B4 l\u00E1\u00BA\u0002\u00A4\u0002\u00B0\u00B4 l\u0002\u00E1\u0002\u00BA\u00A4\u00B0\u00B4", VColorsEmotionPack.CLASSIC),
        VColorsEmotionEntry("k0", "\u001F\u00031,0[[\u001F :):):):):):):):):):):):) \u001F]]\u001F", VColorsEmotionPack.CLASSIC),
    )

    val bdchatEntries: List<VColorsEmotionEntry> = listOf(
        VColorsEmotionEntry("hhmg", "\u001FHa\u001Fshte \u001FHa\u001Fshte \u001FMoi\u001Fra \u001FGel\u001Fam \u001FReee\u001Feeee.. \u001FHa\u001Fha \u001Fhi\u001Fhi \u001FHo\u001Fho", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("hhkl", "\u001FHa\u001Fsthe \u001FHa\u001Fsthe \u001FK\u001Fhida \u001FL\u001Fagse", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("hhgg", "\u001FHa\u001Fsthe \u001FHa\u001Fsthe \u001FG\u001Fora \u001FG\u001Fori", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("hhbb", "\u001FHa\u001Fsthe \u001FHa\u001Fsthe \u001FB\u001Fogol \u001FB\u001Fajai", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("hh", "\u001FJ\u001For\u0002e\u0002 j\u0002o\u0002\u001FR\u001Fe haI\u0002ss\u0002Ha l\u001FO\u001Fi...", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("khek", "\u001F\u00034K\u001F\u000312h\u001Fe\u001Fk \u001F\u00034K\u001F\u000312h\u001Fe\u001Fk \u00034K\u001F\u000312h\u001Fe\u001Fk \u001F\u00034K\u001F\u000312h\u001Fe\u001Fk \u00034K\u001F\u000312h\u001Fe\u001Fk", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("khik", "\u001F\u00034K\u001F\u000312h\u001F\u00039i\u001Fk \u001F\u00034K\u001F\u000312h\u001F\u00039i\u001Fk \u00034K\u001F\u000312h\u001F\u00039i\u001Fk \u001F\u00034K\u001F\u000312h\u001F\u00039i\u001Fk \u00034K\u001F\u000312h\u001F\u00039i\u001Fk", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("khil", "\u0002K\u0002hi\u0002L\u0002 \u0002K\u0002hi\u0002L\u0002", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("ole", "\u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB \u001F\u0002O\u001F\u0002l\u00EB", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("oii", "\u0002\u001FO\u001F\u0002i \u0002\u001FO\u001F\u0002i \u0002\u001FO\u001F\u0002i \u0002\u001FO\u001F\u0002i\u0002i\u0002i\u0002i\u0002i\u0002i\u0002i", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("eii", "\u0002\u001FE\u001F\u0002i \u0002EO\u001F\u0002i \u0002\u001FE\u001F\u0002i \u0002\u001FE\u001F\u0002i\u0002i\u0002i\u0002i\u0002i\u0002i\u0002i", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("joss", "\u00030,1[[ \u0002\u00034\\\u000311\u0002m\u0002\u00034/ \u000314J\u00034o\u000314S\u000314s\u00034S \u00034\\\u000311\u0002m\u0002\u00034/\u0002 \u00030,1]]\u000314", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("omk", "\u001F\u001F\u00031,1\u000314\u001F_ O\u001F\u000315\u00030\u0002\u0002 MoR \u0002K\u0002\u000315hoD\u001F\u000314a _\u001F", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("ug", "\u001FU\u001FiRaaa \u001FG\u001Felammm reeee \u001FAmare\u001F \u001FDhorrr", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("dd", "\u0003 \u00034,1\u001FD\u001Fistingggg\u0003 \u000311,1\u001FD\u001Fistinggg\u0003 \u00033,1\u001FD\u001Fistinggg\u0003 \u00038,1\u001FD\u001Fistinggg\u0003\u0003\u0003 \u0003", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("jb", "\u001F\u0002J\u0002\u001Fibon \u001F\u0002B\u0002\u001Fedonamoy", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("anr", "\u000314A\u00034ay \u000314n\u0002\u00034a r\u000314e \u00034k\u000314\u0002A\u0002\u00034che \u000314a\u0002\u00034A\u0002\u000314y n\u00034A r\u0002E\u0002", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("n1", "n\u0002a\u0002I nA\u0002i\u0002 \u0002N\u0002ai.. ko\u0002N\u0002o sh\u0002An\u0002ti n\u0002a\u0002I", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("ann", "a\u0002M\u0002i n\u0002a\u0002Iii  nA\u0002i\u0002IiIi \u0002N\u0002aiiii.. R\u0002e\u0002eeeeeeee", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("j1", "\u00034,4\u2026\u2026\u2026\u2026\u2026\u2026\u2026\u00031,1 U know soMthinG?? cuRiosiTy is baD for HeaLtH..\u00034,4\u2026\u2026\u2026\u2026\u2026\u2026\u2026", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("jharii", "\u001FB\u001Fuker \u001FU\u001Fpor \u001FP\u001Fara \u001FM\u001Faira \u001FK\u001Foliza \u001FK\u001Fhuila \u001FF\u001Falamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("noli", "\u001FN\u001Foli \u001FC\u001Fhalan \u001FC\u001Fhinos?? \u001FB\u001Fostai \u001FV\u001Foira \u001FH\u001Fandaia \u001FD\u001Fimu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("bati", "\u001FB\u001Fati \u001FC\u001Fhalan \u001FC\u001Fhinos?? \u001FV\u001Falukar \u001FC\u001Fhor \u001FN\u001Fia \u001FG\u001Faser \u001FL\u001Foge \u001FB\u001Fainda \u001FP\u001Fitamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("tokta", "\u001FG\u001Fozari \u001FD\u001Fia \u001FP\u001Fitaia \u001FT\u001Fokta \u001FB\u001Fanamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("latthii", "\u001FL\u001Fatthi \u001FM\u001Faira \u001FC\u001Fhapar \u001FD\u001Faat \u001FK\u001Fhuila \u001FF\u001Falamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("usthaa", "\u001FU\u001Fstha \u001FM\u001Faira \u001FD\u001Faater \u001FM\u001Fari \u001FK\u001Fhuilla \u001FF\u001Falamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("dgm", "\u001FA\u001Fbbe \u001FD\u001Fure \u001FG\u001Fia \u001FM\u001For \u001FJ\u001Fa \u001FF\u001Fut", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("bkld", "\u001FB\u001Feshi \u001FK\u001Fotha \u001FK\u001Foile \u001FD\u001Fustbin \u001FE\u001Fr \u001FK\u001Futta \u001FL\u001Felaia \u001FD\u001Fimu \u001FK\u001Foilam \u001FO\u001Fff \u001FJ\u001Fa", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("dinb", "\u001FH\u001Fey \u001FD\u001Fin \u001FK\u001Fi \u001FA\u001Fr \u001FA\u001Fse \u001FR\u001Fe \u001FD\u001Fin \u001FB\u001Fodlaise \u001FN\u001Fa??", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("tmg", "\u001FU\u001Fhhu \u001FT\u001For \u001FM\u001Fukhe \u001FS\u001Fhutki \u001FM\u001Faser \u001FG\u001Fondho \u001FP\u001Fepsodent \u001FD\u001Fia \u001FD\u001Faat \u001FM\u001Faija \u001FA\u001Fi", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("dupt", "\u001FD\u001Fourer \u001FU\u001Fpor \u001FT\u001Fhak \u001FP\u001Faknami \u001FK\u001Foris \u001FN\u001Fa", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("jutaa", "\u001FJ\u001Futar \u001FB\u001Fari \u001FC\u001Fhinos?? \u001FB\u001Fairai \u001FM\u001Fanush \u001FB\u001Fanamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("ghat", "\u001FB\u001Feshi \u001FK\u001Fotha \u001FK\u001Foile \u001FS\u001Fhat \u001FG\u001Fhat \u001FE\u001Fr \u001FP\u001Fani \u001FK\u001Fhawamu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("edt", "\u001FE\u001Fk \u001FD\u001Fui \u001FT\u001Fin.. \u001FT\u001For \u001FP\u001Fasai \u001FP\u001Fin", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("obtk", "\u001FO\u001Fre \u001FB\u001Fuira \u001FT\u001Fui \u001FK\u001Feno \u001FE\u001Fto \u001FK\u001Fuira. \u001FM\u001For \u001FH\u001Fala", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("hgvb", "\u001FH\u001Faddi \u001FG\u001Fura \u001FK\u001Foira \u001FV\u001Forta \u001FB\u001Fanamu \u001FK\u001Foilam", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("dkhn", "\u001FD\u001Faat \u001FK\u001Felaia \u001FH\u001Fashis \u001FN\u001Fa \u001FM\u001Fodon \u001FE\u001Fr \u001FL\u001Fahan", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("bbk", "\u001FB\u001Farota \u001FB\u001Fajamu \u001FK\u001Foilam", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("chorbi", "\u001FC\u001Fhorbi \u001FK\u001Fi \u001FB\u001Feshi \u001FH\u001Foise \u001FN\u001Fi??", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("gkh", "\u001FG\u001Fura \u001FK\u001Frimi \u001FB\u001Feshi \u001FH\u001Foise \u001FM\u001Fone \u001FH\u001Foi??", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("kdub", "\u001FK\u001Faane \u001FD\u001Fhoira \u001FU\u001Fth \u001FB\u001Fosh \u001FK\u001Foramu", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("aaj", "\u001FA\u001Fjaira \u001FP\u001Fchal \u001FP\u001Farar \u001FT\u001Fime \u001FN\u001Fai.. \u001FD\u001Fure \u001FJ\u001Faia \u001FM\u001For", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("ks", "\u001FK\u001Fopaaaaaaa \u001FS\u001Famsuuu \u001FK\u001Fopaaaaaaaaaa", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("mn", "\u001F\u001F\u0002M\u0002a\u0002T\u0002ha \u0002N\u0002o\u001Fs\u001Fh\u0002T\u0002o ma\u0002N\u0002nn\u001F\u0002N\u0002\u001Fnnn", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("kj", "\u001FK\u001Fopaaaaaaa \u001FJ\u001Fummon \u001FK\u001Fopaaaaaaaaaa \u001FK\u0002o\u0002\u001Fp\u001Fay\u001Fa \u001Ffa\u001Fta \u001Ffa\u001Fta k\u001Foi\u001Fra \u001Ffala\u001F", VColorsEmotionPack.BDCHAT),
        VColorsEmotionEntry("geli", "Ab\u0002B\u0002e\u0002e\u0002 Ha\u0002L\u0002a\u0002Y\u0002\u001F...\u001F \u0002G\u0002eL\u0002ii\u0002i nA H\u0002al\u0002F pan\u0002T\u0002 po\u0002R\u0002a po\u0002Li\u0002ce da\u0002K\u0002um ??", VColorsEmotionPack.BDCHAT),
    )

    val allEntries: List<VColorsEmotionEntry> = classicEntries + bdchatEntries

    private val classicByLowerTrigger: Map<String, String> =
        classicEntries.associate { it.trigger.lowercase() to it.expansion }

    private val bdchatByLowerTrigger: Map<String, String> =
        bdchatEntries.associate { it.trigger.lowercase() to it.expansion }

    fun lookup(
        token: String,
        classicEnabled: Boolean,
        bdchatEnabled: Boolean,
        customShortcuts: Map<String, String> = emptyMap(),
    ): String? {
        if (token.isEmpty()) return null
        val key = token.lowercase()
        if (customShortcuts.isNotEmpty()) {
            customShortcuts[token]?.let { return it }
            customShortcuts.entries.firstOrNull { it.key.equals(token, ignoreCase = true) }?.value?.let { return it }
        }
        if (classicEnabled) {
            classicByLowerTrigger[key]?.let { return it }
        }
        if (bdchatEnabled) {
            bdchatByLowerTrigger[key]?.let { return it }
        }
        return null
    }
}
