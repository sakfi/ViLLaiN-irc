[credit]
addon=ViLLaiN's Mirc Auto Color Addon [Updated version].
option=Basic Auto coloring function, including preview, and easy access to customized prefix, suffix design. Also a whole bunch of wonderful color design. This addon lets u select ur desirable Nick Color options.
coder=Coder : ViLLaiN
email=Contact : ananno_here@yahoo.com
dates= Created : March, 2006. Last Modified : May 2021.
[color-info]
Color=Created by ViLLaiN

alias -l adv {
  .timer 1 7 echo -a 6  =-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=
  .timer 1 8 echo -a 6  It is a SimPlest version of Mirc AUTOCOLOR System
  .timer 1 9 echo -a 6  onlY about some hundred lines. :)
  .timer 1 10 echo -a 6  You Can Change the ScripT..........
  .timer 1 11 echo -a 6     At one condition, Learn First then ediT
  .timer 1 12 echo -a 6     to Avoid Misfunctions. :)
  .timer 1 13 echo -a 6  DonT Duplicate , But Dont Forget to take the idea.
  .timer 1 14 echo -a 6     Use this ScripT as reference. $str($chr(160),22)
  .timer 1 15 echo -a 6  =-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=
  .timer 1 16 echo -a 6  coded by : ViLLaiN server: irc.bdchat.com
  .timer 1 17 echo -a 6  =-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-= 
  .timer 1 18 echo -a 6        ananno_here@yahoo.com is eagerlY waiting...
  .timer 1 19 echo -a 6        for a Bug + advice(useful)  .... :)
  .timer 1 20 echo -a 6  =-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-= 
}

;--------------------------------------------COLORS------------------------------------------START

#spoinp.des off
ON *:input:*:{
  if ($left($1,1) != /) && ($left($1,1) != !) {
    var %c = 1, %text
    while (%c <= $0) {
      ;      if %id {
      if ($gettok($1-,%c,32) isop $chan) { %text = %text %pref.ncol $nick(#,$ifmatch).pnick %suf.ncol | goto next }
      if ($gettok($1-,%c,32) isvo $chan) { %text = %text %pref.ncol $nick(#,$ifmatch).pnick %suf.ncol | goto next }
      if ($gettok($1-,%c,32) ishop $chan) { %text = %text %pref.ncol $nick(#,$ifmatch).pnick %suf.ncol | goto next }
      ;     }      
      if ($gettok($1-,%c,32) ison $chan) { %text = %text %pref.ncol $ifmatch %suf.ncol | goto next }
      if ($gettok($1-,%c,32) !ison $chan) { %text = %text $gettok($1-,%c,32) }
      :next
      inc %c
    }
    var %t = $numtok(%text,32)
    if ($left($1,1) != /) && ($left($1,1) != !) && ($active != Status Window) {
      say $col(%text,%t)
      halt
    } 
  }
}

#spoinp.des end
#tempocol on

alias emotion {
  var %cc = 1, %textt
  while (%cc <= $numtok($1,32)) {
    if ($gettok($1-,%cc,32) = hhmg ) { %textt = %textt Hashte Hashte Moira Gelam Reeeeeee.. Haha hihi Hoho | goto nextt }
    if ($gettok($1-,%cc,32) = lmao ) { %textt = %textt Laughing My ASs off | goto nextt }
    if ($gettok($1-,%cc,32) = ole ) { %textt = %textt Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë Olë | goto nextt }
    if ($gettok($1-,%cc,32) = wc ) { %textt = %textt WelCome | goto nextt }
    if ($gettok($1-,%cc,32) = wb ) { %textt = %textt WelCome Back WelCome Back WelCome Back | goto nextt }
    if ($gettok($1-,%cc,32) = ws ) { %textt = %textt Walaikum Salam | goto nextt }
    if ($gettok($1-,%cc,32) = bye ) { %textt = %textt Bye Bye | goto nextt }
    if ($gettok($1-,%cc,32) = jharii ) { %textt = %textt Buker Upor Para Maira Koliza Khuila Falamu  | goto nextt }
    if ($gettok($1-,%cc,32) = wow ) { %textt = %textt 4,0 1,1 14_ W15oo0O15oo14W _  1,0                                                  | goto nextt }
    if ($gettok($1-,%cc,32) = :p ) { %textt = %textt :þ | goto nextt }
    if ($gettok($1-,%cc,32) = :D ) { %textt = %textt :-D | goto nextt }
    if ($gettok($1-,%cc,32) = gtg) { %textt = %textt Got To Go | goto nextt }
    if ($gettok($1-,%cc,32) = khek) { %textt = %textt 4K12hek 4K12hek 4K12hek 4K12hek 4K12hek | goto nextt }
    if ($gettok($1-,%cc,32) = khik) { %textt = %textt 4K12h9ik 4K12h9ik 4K12h9ik 4K12h9ik 4K12h9ik | goto nextt }
    if ($gettok($1-,%cc,32) = khil ) { %textt = %textt KhiL KhiL | goto nextt }
    if ($gettok($1-,%cc,32) = brb ) { %textt = %textt ßê R14ïgh4t ßåcK | goto nextt }
    if ($gettok($1-,%cc,32) = bbs ) { %textt = %textt 14,1 _ Be 15b0aC15k so14oN _  | goto nextt }
    if ($gettok($1-,%cc,32) = np ) { %textt = %textt 4N14o 4ProBle14mo15s14Ss | goto nextt }
    if ($gettok($1-,%cc,32) = ok ) { %textt = %textt 1O0,1K1,0__ | goto nextt }
    if ($gettok($1-,%cc,32) = thx ) { %textt = %textt Thanks | goto nextt }
    if ($gettok($1-,%cc,32) = lol ) { %textt = %textt 1,1 14_ L15oo0O15oo14L _  | goto nextt }
    if ($gettok($1-,%cc,32) = hmm ) { %textt = %textt 4H5mmmm14[4M14]5mmmm4M | goto nextt }
    if ($gettok($1-,%cc,32) = ty ) { %textt = %textt ThanK YoU | goto nextt }
    if ($gettok($1-,%cc,32) = tc ) { %textt = %textt TaKe CaRe | goto nextt }
    if ($gettok($1-,%cc,32) = rofl ) { %textt = %textt Rolling On The Floor Laughing | goto nextt }
    if ($gettok($1-,%cc,32) = bbs ) { %textt = %textt Be BâcK SooN (na ashLe aRo vaLo) | goto nextt }
    if ($gettok($1-,%cc,32) = noli ) { %textt = %textt Noli Chalan Chinos?? Bostai Voira Handaia Dimu  | goto nextt }
    if ($gettok($1-,%cc,32) = bati ) { %textt = %textt Bati Chalan Chinos?? Valukar Chor Nia Gaser Loge Bainda Pitamu | goto nextt }
    if ($gettok($1-,%cc,32) = tokta ) { %textt = %textt Gozari Dia Pitaia Tokta Banamu | goto nextt }
    if ($gettok($1-,%cc,32) = latthii ) { %textt = %textt Latthi Maira Chapar Daat Khuila Falamu | goto nextt }
    if ($gettok($1-,%cc,32) = usthaa ) { %textt = %textt Ustha Maira Daater Mari Khuilla Falamu | goto nextt }
    if ($gettok($1-,%cc,32) = hhkl ) { %textt = %textt Hasthe Hasthe Khida Lagse | goto nextt }
    if ($gettok($1-,%cc,32) = hhgg ) { %textt = %textt Hasthe Hasthe Gora Gori | goto nextt }
    if ($gettok($1-,%cc,32) = hhbb ) { %textt = %textt Hasthe Hasthe Bogol Bajai | goto nextt }
    if ($gettok($1-,%cc,32) = dgm ) { %textt = %textt Abbe Dure Gia Mor Ja Fut | goto nextt }
    if ($gettok($1-,%cc,32) = bkld ) { %textt = %textt Beshi Kotha Koile Dustbin Er Kutta Lelaia Dimu Koilam Off Ja | goto nextt }
    if ($gettok($1-,%cc,32) = dinb ) { %textt = %textt Hey Din Ki Ar Ase Re Din Bodlaise Na?? | goto nextt }
    if ($gettok($1-,%cc,32) = tmg ) { %textt = %textt Uhhu Tor Mukhe Shutki Maser Gondho Pepsodent Dia Daat Maija Ai | goto nextt }
    if ($gettok($1-,%cc,32) = dupt ) { %textt = %textt Dourer Upor Thak Paknami Koris Na | goto nextt }
    if ($gettok($1-,%cc,32) = jutaa ) { %textt = %textt Jutar Bari Chinos?? Bairai Manush Banamu | goto nextt }
    if ($gettok($1-,%cc,32) = ghat ) { %textt = %textt Beshi Kotha Koile Shat Ghat Er Pani Khawamu | goto nextt }
    if ($gettok($1-,%cc,32) = edt ) { %textt = %textt Ek Dui Tin.. Tor Pasai Pin | goto nextt }
    if ($gettok($1-,%cc,32) = obtk ) { %textt = %textt Ore Buira Tui Keno Eto Kuira. Mor Hala | goto nextt }
    if ($gettok($1-,%cc,32) = hgvb ) { %textt = %textt Haddi Gura Koira Vorta Banamu Koilam | goto nextt }
    if ($gettok($1-,%cc,32) = dkhn ) { %textt = %textt Daat Kelaia Hashis Na Modon Er Lahan | goto nextt }
    if ($gettok($1-,%cc,32) = bbk ) { %textt = %textt Barota Bajamu Koilam | goto nextt }
    if ($gettok($1-,%cc,32) = chorbi ) { %textt = %textt Chorbi Ki Beshi Hoise Ni?? | goto nextt }
    if ($gettok($1-,%cc,32) = gkh ) { %textt = %textt Gura Krimi Beshi Hoise Mone Hoi?? | goto nextt }
    if ($gettok($1-,%cc,32) = kdub ) { %textt = %textt Kaane Dhoira Uth Bosh Koramu | goto nextt }
    if ($gettok($1-,%cc,32) = aaj ) { %textt = %textt Ajaira Pchal Parar Time Nai.. Dure Jaia Mor | goto nextt }
    if ($gettok($1-,%cc,32) = ug ) { %textt = %textt UiRaaa Gelammm reeee Amare Dhorrr | goto nextt }
    if ($gettok($1-,%cc,32) = dd ) { %textt = %textt  4,1Distingggg 11,1Distinggg 3,1Distinggg 8,1Distinggg    | goto nextt }
    if ($gettok($1-,%cc,32) = ks ) { %textt = %textt Kopaaaaaaa Samsuuu Kopaaaaaaaaaa | goto nextt }
    if ($gettok($1-,%cc,32) = asl ) { %textt = %textt 1_ 0,1A 0,1s 0,1L _ | goto nextt }
    if ($gettok($1-,%cc,32) = haha ) { %textt = %textt 4H5á 4H5àHª 4H5áHª 4H5àHª 4H5áHª 4H5áHª 4H5àHª 4H5áHª 4H5àHª  | goto nextt }
    if ($gettok($1-,%cc,32) = asw ) { %textt = %textt AsSalam Wa-AalikuM | goto nextt }
    if ($gettok($1-,%cc,32) = mn ) { %textt = %textt MaTha NoshTo maNnnNnnn | goto nextt }
    if ($gettok($1-,%cc,32) = oii ) { %textt = %textt Oi Oi Oi Oiiiiiii | goto nextt }
    if ($gettok($1-,%cc,32) = eii ) { %textt = %textt Ei EOi Ei Eiiiiiii | goto nextt }
    if ($gettok($1-,%cc,32) = kj ) { %textt = %textt Kopaaaaaaa Jummon Kopaaaaaaaaaa Kopaya fata fata koira fala | goto nextt }
    if ($gettok($1-,%cc,32) = ppl ) { %textt = %textt Peoplezz | goto nextt }
    if ($gettok($1-,%cc,32) = hehe ) { %textt = %textt 9H3èè 9H3èèh 9H3èèh 9H3èèh 9H3èè | goto nextt }
    if ($gettok($1-,%cc,32) = hoho ) { %textt = %textt 0H14ðð 0H14ð15h 0H14ð15h 0H14ð15h 0H14ð15h 0H14ð15h 0H14ðð | goto nextt }
    if ($gettok($1-,%cc,32) = wu ) { %textt = %textt W4as14S uP4p0P | goto nextt }
    if ($gettok($1-,%cc,32) = ?? ) { %textt = %textt ¿?¿?¿ | goto nextt }
    if ($gettok($1-,%cc,32) = geli ) { %textt = %textt AbBee HaLaY... GeLiii nA HalF panT poRa poLice daKum ?? | goto nextt }
    if ($gettok($1-,%cc,32) = lala ) { %textt = %textt laº¤°´ lẤ°´ láº¤°´ láº¤°´ láº¤°´ lẤ°´ láº¤°´ láº¤°´  | goto nextt }
    if ($gettok($1-,%cc,32) = btw ) { %textt = %textt 4,0B0,4Y T4,0H0,4E W4,0AY  | goto nextt }
    if ($gettok($1-,%cc,32) = anr ) { %textt = %textt 14A4ay 14n4a r14e 4k14A4che 14a4A14y n4A rE  | goto nextt }
    if ($gettok($1-,%cc,32) = j1 ) { %textt = %textt 4,41,1 U know soMthinG?? cuRiosiTy is baD for HeaLtH..4,4  | goto nextt }
    if ($gettok($1-,%cc,32) = joss ) { %textt = %textt 0,1[[ 4\11m4/ 14J4o14S14s4S 4\11m4/ 0,1]]14  | goto nextt }
    if ($gettok($1-,%cc,32) = a1 ) { %textt = %textt 15As11T15a4--3L10a4--15Vis11T15a  | goto nextt }
    if ($gettok($1-,%cc,32) = n1 ) { %textt = %textt naI nAi Nai.. koNo shAnti naI  | goto nextt }
    if ($gettok($1-,%cc,32) = ann ) { %textt = %textt aMi naIii  nAiIiIi Naiiii.. Reeeeeeeee   | goto nextt }
    if ($gettok($1-,%cc,32) = hh ) { %textt = %textt Jore joRe haIssHa lOi...   | goto nextt }
    if ($gettok($1-,%cc,32) = k0 ) { %textt = %textt 1,0[[ :):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):):) ]]   | goto nextt }
    if ($gettok($1-,%cc,32) = wtf ) { %textt = %textt 1,114 _ w15ha0T tHe F15iS14h _ | goto nextt }
    if ($gettok($1-,%cc,32) = nm ) { %textt = %textt noT muCh.. | goto nextt }
    if ($gettok($1-,%cc,32) = omg ) { %textt = %textt 14,1 _ O15h0 MY G15o14D _  | goto nextt }
    if ($gettok($1-,%cc,32) = omk ) { %textt = %textt 1,114_ O150 MoR K15hoD14a _ | goto nextt }
    if ($gettok($1-,%cc,32) = jb ) { %textt = %textt Jibon Bedonamoy | goto nextt }

    if $isfile(db\words.spo) {
      if ($readini(db\words.spo,badwords,$gettok($1-,%cc,32)) != $null) { %textt = %textt <bleep> | goto nextt }
      else %textt = %textt $gettok($1-,%cc,32)    
    }
    ;else %textt = %textt $ifmatch
    else %textt = %textt $gettok($1-,%cc,32)
    :nextt
    inc %cc
  }
  return %textt

}

alias col {
  var %tx = $1
  var %tok = $2
  if (%col.norm == on) { 
    if (%pref.col != $null) || (%suf.col != $null) { return %pref.col $+ %spo.nor %b $+ %u $+ $emotion(%tx,%tok) $+ %u $+ %b $+ %suf.col }
    else return %spo.nor $+ %b $+ %u $+ $emotion(%tx,%tok) $+ %u $+ %b
  }
  if (%my.star.one == on) { 
    return %b 12||4¯¯¯¯¯¯¯¯¯ 14 $emotion(%tx,%tok) 4¯¯¯¯¯¯¯¯¯¯12||1,0              %b
  }
  if (%my.star.two == on) { 
    return %b 1|·111|0,0 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 4,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,10,0  1|·111|1,0                %b
  }
  if (%my.star.three == on) { 
    return %b 0,0 4,1 ¸5|4¸ 1,1 1,1 1,1 1,1 1,1:)1,1:)1,10,1 $emotion(%tx,%tok) 1,1:)1,1:)1,1 1,1 1,1 1,1 4,1 ¸5|4¸ 1,0                    %b
  }
  if (%my.star.four == on) { 
    return %b 0,0 14,1 |11:10·11:14|14,1 14,1 14,1 14,1 14,1 14,1 14,1 4,1 $emotion(%tx,%tok) 14,1 14,1 14,1 14,1 14,1 14,1 14,1 14,1|11:10·11:14|  1,0              %b
  }
  if (%my.star.five == on) { 
    return %b 0,1 |0-15-14-4·14-4·14-15-0-| 1,1 1,1 1,1 1,1 4,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 0,1 |0-15-14-4·14-4·14-15-0-| 1,0              %b
  }
  if (%my.star.six == on) { 
    return %b                             00,00:):):):):):):):):):)  34,0 $emotion(%tx,%tok)14,1 00,00 :):):):):):):):):):)                                                                                                            %b
  }
  if (%my.star.seven == on) { 
    return %b _0,1_1,1 1,1 1,1 1,1 1,1 4,1 $emotion(%tx,%tok) 1,1 0,1__                                                    %b
  }
  if (%KooLColorS.one == on) { 
    return %b 0,0 0,1 14.10:14,1. 1,11,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 4,1 $emotion(%tx,%tok) 1,11,1   1,1 1,1 1,1 1,1 1,1 1,1 1,1 0,1 14.10:14,1. 1,0                 %b
  }
  if (%KooLColorS.two == on) { 
    return %b 1,1 4,1 4,1 4,1 15,1]11,1,10,1,15,1[4,1 4,1 4,1 4,1 4,1 4,1 4,1 4,1 $emotion(%tx,%tok) 15,1 4,1 4,1 4,1 4,1 4,1 4,1 4,1 15,1]11,1,10,1,15,1[4,1 4,1 4,1 4,11,1  1,0              %b
  }
  if (%KooLColorS.three == on) { 
    return %b 0,0  1,1 11¸15¸11¸5·4·5·11¸15¸11¸ 1,11,1 1,1 1,1 1,1 1,1 1,1 1,1 1,11,11,11,111,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,11,11,1 1,11,111¸15¸11¸5·4·5·11¸15¸11¸   %b
  }
  if (%KooLColorS.four == on) { 
    return %b 1,1 4.11,1¸10·11,1¸4. 11,1 1,11,11,11,1 1,1 1,1 1,1 1,1 1,1 1,11,11,115,1 $emotion(%tx,%tok) 1,11,11,11,1 1,1 1,1 1,1 1,1 1,1 1,1 1,11,14.11,1¸10·11,1¸4. 1,0                    %b
  }
  if (%KooLColorS.five == on) { 
    return %b 5,1 .4·1,115¸4·5.1,1 1,1 1,1 1,11,1 1,1 1,1 14,1 $emotion(%tx,%tok) 1,11,11,1 1,1 1,1 1,1 1,1 5,1 .4·1,115¸4·5. %b
  }
  if (%my.one == on) { 
    return  $emotion(%tx,%tok) 
  }
  if (%col.one == on) { 
    return %b  0,014,0_14 14  |1,1 1,1 1,1 1,1 1,1 15,1 _ 14 4¸ 1,1 1,1 1,1 0 $emotion(%tx,%tok) 1,1 1,1 1,1 4¸14,1 15 _1,1 1,1 1,1 1,1 14,0| 14 _   %b
  }
  if (%col.two == on) {
    return %b 0,0 0,0 14,1 0·150·141,1 1,1 1,1 1,1 1,1 1,1 0,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 1,1 14,1 0·150·14                                    %b
  }
  if (%col.three == on) { 
    return 4|1,14,0|0,0 0,0 0,0 0,0 0,0  14 $emotion(%tx,%tok) 0,0 0,0 0,0 0,0 0,04|1,14,0|
  }
  if (%col.four == on) { 
    return 15.14.1.x14x15x]0,0 0,0 0,0 0,0 0,0 0,0 2 $emotion(%tx,%tok) 0,0 0,0 0,0 0,0 0,0 0,0 0,0 15[x14x1x.14.15.
  }
  if (%col.five == on) { 
    return 14_0,114_0,0 0,0 0,0 0,0 0,0 4 $emotion(%tx,%tok) 0,0 0,0 0,0 0,0 0,0 14_0,114_ 
  }
  if (%col.six == on) { 
    return 0,0 14,1 |11:10·11:14|14,1 14,1 14,1 14,1 14,1 14,1 14,1 4,1 $emotion(%tx,%tok) 14,1 14,1 14,1 14,1 14,1 14,1 14,1 14,1|11:10·11:14|  
  }
  if (%col.seven == on) { 
    return 1 [15,1 [ 1. . . 14 15,0[1 . . 0 $emotion(%tx,%tok) 1,1 . . 0]15,14 1 . . . 15] 1,0]1,0  
  }
  if (%col.eight == on) { 
    return 15,1ì14ì14§í15í1,1 . 7,1 $emotion(%tx,%tok) 1,1 . 0,115ì14ì14§í15í1,0                   
  }
  if (%col.nine == on) { 
    return 15£14,15£1,7£ 5,17 14,1×0×14×1. . 7 $emotion(%tx,%tok) 1,1. .14,1×0×14× 7,157,7 1,7£14,15£15,0£
  }
  if (%col.10 == on) { 
    return 14,13»15»9»0,6¦9,13«15«14«13. 0 $emotion(%tx,%tok) 13,13..14,13»15»9»0,6¦9,13«15«14«
  }
  if (%col.11 == on) { 
    return 14,1«0| 4¨ 0|14»15»1.. 0 $emotion(%tx,%tok) 1,1..15«14,1«0| 4¨ 0|14»
  }
  if (%col.12 == on) { return  13,10|!*!130_| 6.14.6.0. 13 $emotion(%tx,%tok)  0.6.14.6. 13,10|!*!13,10_|
  }
  if (%col.13 == on) { 3,1Ï0Ï9 4.9 0Ï3Ï1. 0 $emotion(%tx,%tok) 1,1..3,1Ï0Ï9 4.9 0Ï3Ï
  }
  if (%col.14 == on) { return 4,1¥0$4,1¥11,1 $emotion(%tx,%tok) 4,1¥0,1$4,1¥
  }
  if (%col.15 == on) { return 12,2»0,12©12,2«4. 0 . 4|2..11 $emotion(%tx,%tok) 2,2..4| 0 . 4.12,2»0,12©12,2«
  }
  if (%col.16 == on) { return 14,1[0,1_15¦0_14]3=9=3=1.15 $emotion(%tx,%tok) 1,1.3,1=9=3=114,1[0,1_15¦0_14]
  }
  if (%col.17 == on) { return 4. 14. 15. 12 «2 $emotion(%tx,%tok) 212» 15 . 14. 4.15,1
  }
  if (%col.18 == on) { return 1,1..14,14 0,0 15,15 12,12 14,1-15=015=14- 12,12.0,0.15,15.13,131,1.. $emotion(%tx,%tok) 1,1..14,14 0,0 15,15 12,12 14,1-15=015=14- 12,12.0,0.15,15.13,131,1..
  }
  if (%col.19 == on) { return 0,1|{14,1|0/\14|0,12-=-14,1|0/\14|0,1  $emotion(%tx,%tok)  14,1|0/\14|0,12-=-14,1|0/\14|0,1}|
  }
  if (%col.20 == on) { return 14,1[15,14[0,15[0,14§0,15]15,14]14,1]4,1. . . 0 $emotion(%tx,%tok) 4,1. . .14,1[15,14[0,15[0,14§0,15]15,14]14,1]
  }
  if (%col.21 == on) { return 4,8æ5æ4æ8,4ö7ö8ö4,8æ5æ4æ 8.14 $emotion(%tx,%tok) 8,8.4,8æ5æ4æ8,4ö7ö8ö4,8æ5æ4æ
  }
  if (%col.43 == on) { return 14,15§15,14§0,1§2,0»12»0. 1 $emotion(%tx,%tok) 0,0.12,0«2«0,1§15,14§14,15§
  }
  if (%col.42 == on) { return 12¿2,12¿12,2¿14,12¿15,2¿0,12¿10,2»11,12»12.0,12 $emotion(%tx,%tok) 12,12.11,12«10,2«0,12¿15,2¿14,12¿12,2¿2,12¿12,0¿
  }
  if (%col.41 == on) { return 7,1|0,4©15©0©07,1| 7|1. 4 $emotion(%tx,%tok) 1,1.7| 7|0,4©15©0©7,1|
  }
  if (%col.40 == on) { return 4,4 8,8 12,12.5,15»4»15,15. 12 $emotion(%tx,%tok) 15,15.4,15«5«12,12 8,8 4,4.
  }
  if (%col.39 == on) { return 12¦2¦4,14×5×4× 14. 1 $emotion(%tx,%tok) 14,14[4 4×5×4×2¦12¦
  }
  if (%col.38 == on) { return 8§9§3§10§4§12§-4¦0. 12 $emotion(%tx,%tok) 0,0.4,0¦12-§4§10§3§9§8§
  }
  if (%col.37 == on) { return 11,1(¯11,10¯11,1¯ 10/11,1 $emotion(%tx,%tok) 10,1\ 11,1¯11,10¯11,1¯) 
  }
  if (%col.36 == on) { return 10,11«11,10«1,10º10,1¦11,1 $emotion(%tx,%tok) 10,1|11,10|10,11|
  }
  if (%col.35 == on) { return 12,0|12,2|1,2|2,1|0,1 $emotion(%tx,%tok) 2,1|1,2|12,2|12,0|
  }
  if (%col.34 == on) { return 8,0[0,8[4,8[8,4[5,4[4,5[1,5[5,1[0,1 $emotion(%tx,%tok) 5,1]1,5]4,5]5,4]8,4]4,8]0,8]8,08,0]
  }
  if (%col.33 == on) { return 11,1ð10,1º11,1«10,1[11 $emotion(%tx,%tok) 10,1]11,1»10,1º11,1ð
  }
  if (%col.32 == on) { return 12,12 x11,11.12,12.11,12 $emotion(%tx,%tok) 12,12 11,11x12,12 .
  }
  if (%col.31 == on) { return 11,11 x11,1112,12.11,11.12,11 $emotion(%tx,%tok) 11,11 12,12x11,11 .
  }
  if (%col.30 == on) { return 6¨4¨13°7º10©12o4[0,2 $emotion(%tx,%tok) 4]12o10©7º13°4¨6¨
  }
  if (%col.29 == on) { return 11,1«10,1[8,1°11,1 $emotion(%tx,%tok) 8,1°10,1]11,1»
  }
  if (%col.28 == on) { return 9,1«3,1[8,1°9,1 $emotion(%tx,%tok) 8,1°3,1]9,1»
  }
  if (%col.27 == on) { return 1,1xx 14,14.0,1 $emotion(%tx,%tok) 14,14x 1,1xx
  }
  if (%col.26 == on) { return 12,1<\11,1|12,1/>11,1 $emotion(%tx,%tok) 12,1<\11,1|12,1/>
  }
  if (%col.25 == on) { return 12,1»»2,1»»11,1 $emotion(%tx,%tok) 2,1««12,1««
  }
  if (%col.24 == on) { return 2,0|11,1 «10,1º11,1«11,1 $emotion(%tx,%tok) 11,1»10,1º11,1» 2,0|
  }
  if (%col.23 == on) { return 9,0~0,9@3,9#9,1%9,1 $emotion(%tx,%tok) 0,19,1%3,9#0,9@9,09,0~
  }
  if (%col.22 == on) { return 1»1,115»15,151¥1,115«1«4,10,1 $emotion(%tx,%tok) 4,11»1,115»15,151¥1,115«1«
  }
  if (%col.44 == on) { return 11,1»[12,1»º»11,1 $emotion(%tx,%tok) 12,1«º«11,1]«
  }
  if (%col.45 == on) { return 11,1[ 10,1[11,1 $emotion(%tx,%tok) 10,1] 11,1]
  }
  if (%col.46 == on) { return 1,15`%15,1¾1`0,1 $emotion(%tx,%tok) 1,1.15,1¾1,15%15,151´
  }
  if (%col.47 == on) { return 15,0«15,0¼0,15¼»1,15 $emotion(%tx,%tok) 0,15«0,15¼15,0¼»
  }
  if (%ColorZ.1 == on) { return 0,0 1,1 0.15.14.ҳ̲15Ҳ̳14ҳ̲1,1 1,1 1,1 1,1 1,1 0,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 14ҳ̲15Ҳ̳14ҳ̲14.15.0. 0,0:):)  }
  if (%ColorZ.2 == on) { return           00,04| 01,04 01,04 01,04Ҳ̳04,01ҳ̲ 04,01 04,01 04,01 04,01 04,01 04,01 04,01 04,01 04,01 04,01 00,01 $emotion(%tx,%tok) 01,01 04,01 04,01 04,01 04,01ҳ̲01,04Ҳ̳ 01,04 01,04 00,04|0,0 :) 0,0 :) 0,0 :) 0,0 :) 0,0 :) 0,0 :) 0,0 :) 0,0 :) 0,0 :) 0,0 :)                                   }
  if (%ColorZ.3 == on) { return 0,0  1,1 1,1 1,115-14+15-4,14,44,11,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 0 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 4,14,44,115-14+15-1,1 1,1 1,1   }
  if (%ColorZ.4 == on) { return 0,0 0,0 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 0=15x0,115,1x0=1,1 1,1 1,1 1,1 11 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 0=15x0,115,1x0=1,1 1,1 1,1 1,1 1,1 1,11,1 1,1 1,1  }
  if (%ColorZ.5 == on) { return 0,0  0,1 ¯¯¯¯¯1,0¯¯¯¯0,0.2 $emotion(%tx,%tok) 0,0. 1,0¯¯¯¯0,1¯¯¯¯¯                        }
  if (%ColorZ.6 == on) { return 0,0 0,0 0,0 1,1 1,1 1,1 9ɲ15ղ9ɳ 1,1 1,1 1,1 1,1 11,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 1,1 9ɲ15ղ9ɳ 1,1 1,1 1,1 }
  if (%ColorZ.7 == on) { return 1,1 1,1 1,1 1,1 1,1 119ʳɲ15ʳղʳ9ɳʳ1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 1,1 0,1 $emotion(%tx,%tok) 1,1 1,1 1,1 1,1 119ʳɲ15ʳղʳ9ɳʳ11 1,1 1,1 1,1 1,1 0,0:):):):):) }
  if (%ColorZ.8 == on) { return 15,15 14,14 0,1 $emotion(%tx,%tok) 14,14 15,15  }
  if (%ColorZ.9 == on) { return 8,1æ7,1æ4,1æ9,1æ11,1æ10,1æ12,1æ13,1æ6,1æ14,1æ15,1æ0,1æ13,1/1,13/13,13.0,13 $emotion(%tx,%tok) 13,13.1,13\13,1\0,1æ15,1æ14,1æ6,1æ13,1æ12,1æ10,1æ11,1æ9,1æ4,1æ7,1æ8,1æ }
  if (%ColorZ.10 == on) { return 15,0¦|0,15¦|14,15¦|15,14¦|1,14¦|14,1¦|15,01 $emotion(%tx,%tok) 14,1|¦1,14|¦15,14|¦14,15|¦0,15|¦15,0|¦ }
  if (%ColorZ.11 == on) { return 5,4æ4,5æ1,5æ5,1æ8,1 $emotion(%tx,%tok) 5,1æ1,5æ4,5æ5,4æ }
  if (%ColorZ.12 == on) { return 3,9æ9,3æ1,3æ3,1æ0,1 $emotion(%tx,%tok) 3,1æ1,3æ9,3æ3,9æ }
  if (%ColorZ.13 == on) { return 9,1(8,1 $emotion(%tx,%tok) 9,1) }
  if (%ColorZ.14 == on) { return 1,1 9,1« $emotion(%tx,%tok) 9,1»  }
  if (%ColorZ.15 == on) { return 11,0Æ10,11Æ1,10Æ10,1Æ..»11,1»1,1..0,111,1 $emotion(%tx,%tok) 0,11,1..11,1«10,1«..Æ1,10Æ10,11Æ11,0Æ }
  if (%ColorZ.16 == on) { return 12,0<0,12<2,12>12..0,12°º15,12 $emotion(%tx,%tok) 0,12°º12..2,12<0,12>12,0> }
  if (%ColorZ.17 == on) { return 3=9©3,9©9,3©38,03 $emotion(%tx,%tok) 9,3©3,9©9,0©3= }
  if (%ColorZ.18 == on) { return 9,13,19,10,1 $emotion(%tx,%tok) 9,13,19,1 }
  if (%KooL.1 == on) { return 2,1«12,2«2,12«12,1211,12 $emotion(%tx,%tok) 2,12»12,2»2,1» }
  if (%KooL.2 == on) { return 10,0§1,10§10,10.1,10§10,1§1,1.10,1§1,10§10,10.11,10[0,10[10,10.0,10 $emotion(%tx,%tok) 10,10.0,10]11,10]10,10.1,10§10,1§1,1.10,1§1,10§10,10.1,10§10,0§ }
  if (%KooL.3 == on) { return 5,1«6,5«5,6«6,60,6 $emotion(%tx,%tok) 5,6»6,5»5,1» }
  if (%KooL.4 == on) { return 15,15i14,14!3,1 '9,1« 4,1 $emotion(%tx,%tok) 1,1 9,1»3,1' 14,14!15,15i }
  if (%KooL.5 == on) { return 11,1»[12,1»º»9,1 $emotion(%tx,%tok) 12,1«º«11,1]« }
  if (%KooL.6 == on) { return  4,4.8,4°7,4º0,4§7,4º8,4°7,4»8,4»0,4»4,4.15,4[0,4[4,40,4 $emotion(%tx,%tok) 4,40,4]15,4] 4,40,4«8,4«7,4«8,4°7,4º 0,4§7,4º8,4°4,4. }
  if (%KooL.7 == on) { return 4,0«5,0«4,0°º /0,4/4,4.15,4[4,4.15,4 $emotion(%tx,%tok) 4,4.15,4]4,4.0,4\4,0\ º°5,0»4,0» }
  if (%KooL.8 == on) { return 5,1«4,5«5,4«4,40,4 $emotion(%tx,%tok) 5,4»4,5»5,1» }
  if (%KooL.9 == on) { return 1,1,8,17,14,15,11,1..4,1°º8,1 $emotion(%tx,%tok) 4,1º°1,1..5,14,17,18,11,1. }
  if (%KooL.10 == on) { return 14,1«15,14«14,15«15,151,15 $emotion(%tx,%tok) 14,15»15,14»14,1» }
  if (%KooL.11 == on) { return 3,1«9,3«3,9«9,91,9 $emotion(%tx,%tok) 3,9»9,3»3,1» }
  if (%KooL.12 == on) { return 15,1ð14,1º15,1«14,1[8,1 $emotion(%tx,%tok) 14,1]15,1»14,1º15,1ð }
  if (%saku.1 == on) { return 6,15<8,1O5,7-8,1O6,15>8,10 $emotion(%tx,%tok)10,10 5,15<8,1O1,7-8,1O5,15> }
  if (%saku.2 == on) { return 11,1·=»«= 0,4  $emotion(%tx,%tok) 11,1 =»«=· }
  if (%saku.3 == on) { return 15,13Æ0,6Æ15,5Æ14,4Æ11,14 $emotion(%tx,%tok) 15,4Æ0,5Æ15,6Æ14,13Æ }
  if (%saku.4 == on) { return 01,01 01,01 11,01°13,01}06,01{10,01° 00,01 11,01 $emotion(%tx,%tok) 01,01 01,01  10,01°06,01}13,01{11,01° 01,01 01,01 }
  if (%saku.5 == on) { return 15,0º14,15-15,14×15,1º0,1 0,1 0,1 0,1 0,1 0,1 15[ 14[ 0,1 0,1 11 0,1 $emotion(%tx,%tok) 0,1 0,1 14 ]15 ]0,1 0,1 0,1 0,1 0,1 0,1 14,1º15,14×0,15-15,0º                   }
  if (%saku.6 == on) { return  11,1[8,1 $emotion(%tx,%tok) 11,1] }
  if (%saku.7 == on) { return   1,1 1,1 1,1 1,1 15,1_·14,1·=¤1,1 1,1 1,1 1,1 11,1  $emotion(%tx,%tok) 11,1 1,1 1,1 1,1 14,1¤=·15,1·_1,1 1,1 1,1 1,1    }
  if (%saku.8 == on) { return   123 . .4  $emotion(%tx,%tok) 3. .12  }
  if (%saku.9 == on) { return    01,01 01,01 01,01 01,0101,01 01,01 01,01 01,0101,01 01,01 01,01 01,0101,01 01,01 01,01 01,0104°01,01..15,01  $emotion(%tx,%tok) 1,1..04,01°01,01 01,01 01,01 01,0101,01 01,01 01,01 01,0101,01 01,01 01,01 01,0101,01 01,01 01,01 01,01              }

  if (%AriF.one == on) { 
    return 8,1 $emotion(%tx,%tok)  
  }
  if (%AriF.two == on) {
    return 4»4,41»5,514¥4,1«0« $emotion(%tx,%tok) »1,14»5,514¥4,41«4«   
  }
  if (%AriF.three == on) { 
    return 9,9.3,3.9,1[9,1 $emotion(%tx,%tok) 9,1]1,13,3.9,9.
  }
  if (%AriF.four == on) { 
    return 9,9.3,3.1,1. 3,1«ºôº» 1,1.3,3.1,9 $emotion(%tx,%tok) 3,3.1,1. 3,1«ºôº» 1,1.3,3.9,9.
  }
  if (%AriF.five == on) { 
    return 7,8«8,7«4,8 $emotion(%tx,%tok) 8,7»7,8» 
  }
  if (%AriF.six == on) { 
    return 8,0[0,8[4,8[8,4[5,4[4,5[1,5[5,1[0,1 $emotion(%tx,%tok) 5,1]1,5]4,5]5,4]8,4]4,8]0,8]8,0
  }
  if (%AriF.seven == on) { 
    return 15,1ð14,1º15,1«14,1[15 $emotion(%tx,%tok) 14,1]15,1»14,1º15,1ð
  }
  if (%AriF.eight == on) { 
    return 8,0~^v0,8^v7,8^v8,7^v1,7^v7,1^v~8,1 $emotion(%tx,%tok) 7,1~v^1,7v^8,7v^7,8v^0,8v^8,0v^~
  }
  if (%AriF.nine == on) { 
    return 4,1<9,1º7ë13«6o11@6o4©9º12«11,1 $emotion(%tx,%tok) 12,1»9º4©6o11@6o13»7ë9º4,1>
  }
  if (%AriF.10 == on) { 
    return 9,0\0,9\3,9\9,3\0,3\9,3\0,3 $emotion(%tx,%tok) 9,3/0,3/9,3/3,9/0,9/9,0/
  }
  if (%AriF.11 == on) { 
    return 8,0\0,8\7,8\7,8\0,7\8,7\0,7 $emotion(%tx,%tok) 8,7/0,7/8,7/7,8/0,8/8,0/
  }
  if (%AriF.12 == on) { return 15,12±4,55,114,1«15¥14»15,12±12. 11 $emotion(%tx,%tok) 0,5 0,4 0,7 0,8 0,7 0,4 0,5 0,1
  }
  if (%AriF.13 == on) { return 2,1«12,2«2,12«0,1 $emotion(%tx,%tok) 2,12»12,2»2,1»
  }
  if (%AriF.14 == on) { return 1,124,1¯0,2 $emotion(%tx,%tok) 4,1¯1,12
  }
  if (%AriF.15 == on) { return 15,15xx12,12xxx0,12 $emotion(%tx,%tok) 12,12xxx15,15xx
  }
  if (%AriF.16 == on) { return 10,1(10,1¯11,2¯10,1¯15,1 $emotion(%tx,%tok) 10,1¯11,2¯10,1¯)
  }
  if (%AriF.17 == on) { return 10,1¥15,1¤10,1±15,1¤10,1¥15,1 $emotion(%tx,%tok) 10,1¥15,1¤10,1±15,1¤10,1¥
  }
  if (%AriF.18 == on) { return 4ºo.0[4,0 $emotion(%tx,%tok) 4]0.oº
  }
  if (%AriF.19 == on) { return 12,1<\0,1|12,1/>15,1 $emotion(%tx,%tok) 12,1<\0,1|12,1/>
  }
  if (%AriF.20 == on) { return 8,2«2,8»11,2«2,11»9,2«2,9»0,1 $emotion(%tx,%tok) 2,9«9,2»2,11«11,2»2,8«8,2»
  }
  if (%AriF.21 == on) { return 12,1»»2,1»»0,1 $emotion(%tx,%tok) 2,1««12,1««
  }
  if (%AriF.43 == on) { return 4,11*11,4*4,11*11,4*4,11*1,4 $emotion(%tx,%tok) 4,11*11,4*4,11*11,4*4,11*
  }
  if (%AriF.42 == on) { return 4,1[ 5,1[0,1 $emotion(%tx,%tok) 5,1] 4,1]
  }
  if (%AriF.41 == on) { return 11,1»[12,1»º»0,1 $emotion(%tx,%tok) 12,1«º«11,1]«
  }
  if (%AriF.40 == on) { return 1»1,115»15,151¥1,115«1«4,10,4 $emotion(%tx,%tok) 4,11»1,115»15,151¥1,115«1«
  }
  if (%AriF.39 == on) { return 9,0~0,9@3,9#9,1%0,4 $emotion(%tx,%tok) 0,19,1%3,9#0,9@9,09,0~
  }
  if (%AriF.38 == on) { return 15,12>>12,2>>0,1 $emotion(%tx,%tok) 12,2<<15,12<<
  }
  if (%AriF.37 == on) { return 11,1ð10,1º11,1«10,1[0,4 $emotion(%tx,%tok) 10,1]11,1»10,1º11,1ð
  }
  if (%AriF.36 == on) { return 11,11.12,12.2,2.0,4 $emotion(%tx,%tok) 2,2.12,12.11,11.
  }
  if (%AriF.35 == on) { return 4,4.5,5.0,4 $emotion(%tx,%tok) 5,5.4,4.
  }
  if (%AriF.34 == on) { return 10,1«11,10«10,11«1,11 $emotion(%tx,%tok) 10,11»11,10»10,1»
  }
  if (%AriF.33 == on) { return 7,1«8,7«4,8«1,8 $emotion(%tx,%tok) 4,8»8,7»7,1» }
  if (%AriF.32 == on) { return 12,0|12,2|1,2|2,1|0,1 $emotion(%tx,%tok) 2,1|1,2|12,2|12,0| }
  if (%AriF.31 == on) { return 5,1«4,5«5,4«0,4 $emotion(%tx,%tok) 5,4»4,5»5,1» }
  if (%AriF.30 == on) { return 4»4º4»12[12,0 $emotion(%tx,%tok) 12]4«4º4« }
  if (%AriF.29 == on) { return 0,11[0,15[0,14[11,14 $emotion(%tx,%tok) 0,14]0,15]0,11] }
  if (%AriF.28 == on) { return 1,1111,1¯1,11 $emotion(%tx,%tok) 11,1¯1,11 }
  if (%AriF.27 == on) { return 14,11«11,15«15,14«11,14 $emotion(%tx,%tok) 15,14»11,15»14,11» }
  if (%AriF.26 == on) { return 9,1(¯9,3¯9,1¯ 9/0,1 $emotion(%tx,%tok) 9,1\ 9,1¯9,3¯9,1¯) }
  if (%AriF.25 == on) { return »(1,15»1,15 $emotion(%tx,%tok) 15,15.1,15«)« }
  if (%AriF.24 == on) { return 12,12.2,2.1,1.12,0[12,0 $emotion(%tx,%tok) 12,0]1,1.2,2.12,12. }
  if (%AriF.23 == on) { return 9,9.3,3.1,1.9,0[3,0 $emotion(%tx,%tok) 9,0]1,1.3,3.9,9. }
  if (%AriF.22 == on) { return 8,8.7,7.1,1.7,0[7,0 $emotion(%tx,%tok) 7,0]1,1.7,7.8,8. }
  if (%AriF.44 == on) { return 4,1\1,4\7,4\4,7\8,7\7,8\0,8\8,01,8 $emotion(%tx,%tok) 0,8/7,8/8,7/4,7/7,4/1,4/4,1/ }
  if (%AriF.45 == on) { return 3,1\1,3\9,3\3,9\0,9\9,01,9 $emotion(%tx,%tok) 0,9/3,9/9,3/1,3/3,1/ }
  if (%AriF.46 == on) { return 1,15`%15,1¾1`0,1 $emotion(%tx,%tok) 1,1.1,1.15,1¾1,15%15,151´ }
  if (%AriF.47 == on) { return 15,0«15,0¼0,15¼»13,15 $emotion(%tx,%tok) 0,15«0,15¼15,0¼»  }
  if (%Sakib.48 == on) { return 15,14110,110,1 10,1 9 _10,1-4·9,1=4·10,1-1,11,11,11,11,11,11,11,1a1,1a1,1a1,1a1,11,11,11,11,11,11,11,11,11,11,14,1 $emotion(%tx,%tok) 1,11,11,11,11,11,11,11,11,11,11,11,11,11,1a1,1a1,1a1,11,11,11,11,11,11,11,11,11,11,11,11,1a 110,1-4·9,1=4·10,1-9_ 10,1 10,1 15,14  }

  if (%col.block == on) {
    if (%pref.col != $null) && (%suf.col != $null) { return %pref.col $+ %spo.nor %b $+ %u $+ $spoblock($emotion(%tx,%tok)) $+  $+ %u $+ %b $+ %suf.col }
    else return %spo.nor %b $+ %u $+ $spoblock($emotion(%tx,%tok)) $+ %u $+ %b
  }
  if (%col.randcol == on) {
    return %b $+ %u $+ $randcol($emotion(%tx,%tok)) $+  $+ %u $+ %b
  }
  if (%col.ascii == on) {
    if (%pref.col != $null) && (%suf.col != $null) { return %pref.col $+ %spo.nor %b $+ %u $+ $ascii($emotion(%tx,%tok)) $+  $+ %u $+ %b $+ %suf.col }
    else return %spo.nor %b $+ %u $+ $ascii($emotion(%tx,%tok)) $+ %u $+ %b
  }
  if (%col.sublin == on) {
    return %b $+ %u $+ $sublin($emotion(%tx,%tok)) $+  $+ %u $+ %b
  }
  if (%col.bw == on) {
    return 0,0 0,0 1,0_0,1¯0 x14·15· 1,1 1,1   $bw($emotion(%tx,%tok)) 1,1 1,1 1,1 14·15·0x 0,1¯1,0_
  }
  if (%col.Matrix == on) {
    return 0,0 0,0 1,0_0,1¯0 x14·15· 1,1 11,1 $+ %u $+ $Matrix($emotion(%tx,%tok)) $+  $+ %u $+ %b1,1 1,1 1,1 14·15·0x 0,1¯1,0_
  }

}
#tempocol end
menu channel,menubar {
  -
  ☻ ViLLain Color Snippet
  .$iif($dialog(spocol) == spocol,Close,Open) : { 
    $iif($remote = 0,remote on,)
    set %spocol.img spocol.bmp
    set %nickcol.img sponickcol.bmp
    $iif($dialog(spocol) == spocol,dialog -x spocol,spocol) 
    chknf
  } 
  -
}

on *:load:{ 
  chk.basedir
  set %spocol.img spocol.bmp
  set %nickcol.img sponickcol.bmp
  set %spocol.nor on
  echo -a 10 You will need at least Mirc Version 6.1x to use this script 
  echo -a 10 Dounload Mirc Latest versions at Http://www.bdchat.com
  if ($version < 6.12) { 
    .echo -a 6 Mirc Recommended Version not detected .. 
    .echo -a 6 Unloading $scriptdirmycol.spo Script ......
    .timer 1 3 unload -rs mycol.spo 
    .echo -a 6 Script Unloaded 
  }
  else { 
    .echo -a 10 Recommended version Detected. 
    .timer 1 1 echo -a 10 Loading Script.
    .timer 1 2 echo -a 10 ....
    .timer 1 3 echo -a 10 ..
    .timer 1 4 echo -a 10Script mycol.spo Loaded.
    .timer 1 5 echo -a 10Your Script is located at : $scriptdir
    .timer 1 6 echo -a 10 For any Bug Mail 14||1Unknown_me14|| 10at 12ananno_here@yahoo.com
    adv
  }
}
on *:unload:{ 
  unset %curr.des.ti
  unset %curr.des
  unset %spocol*
  unset %nickcol*
  unset %spoinp
  unset %spo.nor
  unset %pref.col
  unset %suf.col
  unset %od*
  unset %vd*
  unset %np*
  unset %col*
  unset %my.star*
  unset %KooLColorS*
  unset %ColorZ*
  unset %KooL*
  .echo -a 10 Preparing to unload mycol.spo
  .echo -a 10 Unloading Script.
  .timer 1 1 echo -a 10 ......
  .timer 1 2 echo -a 10 ...
  .timer 1 3 echo -a 10 .
  .timer 1 4 echo -a 10 mycol.spo Script Unloaded.
  .timer 1 5 echo -a 10 Thanks for using this Script.
  .timer 1 6 echo -a 10-------------------------------------------------
  .timer 1 7 echo -ea 12To load mycol.spo again type: /load -rs $scriptdirmycol.spo
  .timer 1 7 echo -ea 4 if you faced any unrecognised problem , dounload the script again from internet.
  .timer 1 7 echo -ea 5 Location : 12 http://www.bdchat.com/ 
}
--------------------------------------------COLORS------------------------------------------END
alias spocol {
  dr.spocol %pref.col $+ %spo.nor $+ %b $+ %u Text Example  $+ %u $+ %b $+ %suf.col
  dr.nickcol %pref.ncol $+ Electra $+ %suf.ncol
  dialog -mr spocol spocol
}

dialog spocol {
  title "saKib-RonG - AutoColor System  By © saKib"
  icon bc.ico
  size -1 -1 200 140
  option dbu
  button "",100,1 1 1 1,ok hide
  button "",101,1 1 1 1,cancel hide
  radio "on",1,5 5 20 10,group
  radio "off",2,27 5 20 10,
  list 3,10 35 100 55,vsbar
  text "PREVIEW :",4,10 85 30 10,
  icon 5,10 95 260 10, %spocol.img , left 
  tab "Normal",6,5 15 180 110,
  tab "Design",7  
  tab "Nick-Color",29
  tab "Extra",8
  text "ForeColor",9,10 35 30 10,
  combo 11,42 35 50 50, edit drop
  text "BackColor",10,10 50 30 10,
  combo 12,42 50 50 50, edit drop
  text "PrefiX",13,100 35 20 10,
  edit "",14,122 35 40 10,autohs
  text "SuffiX",15,100 50 20 10,
  edit "",16,122 50 40 10,autohs
  check "BOLD",17,92 110 30 10,
  check "UNDERLINE",18,132 110 40 10,
  box "",19,20 27 140 90,tab 8
  text "More Extra features of this Auto Color Script",20,26 32 110 10,tab 8
  text "..will be added soon.",21,26 40 100 10,tab 8
  text "For.. 1. BUG! report.",22,26 50 100 6,tab 8
  text "          2. Useful Advice.",23,26 57 100 6,tab 8
  text "          3. Help about this script.",24,26 64 100 6,tab 8
  text "Please mail to saKib",25,26 75 100 6,tab 8
  link "ananno_here@yahoo.com",26,26 83 100 10,tab 8
  text "or you can catch me at bdchat.com chat-room",50,26 95 140 10,tab 8
  link "irc.bdchat.com",51,26 107 100 10,tab 8
  button "Test the Design",43,10 110 50 10,flat
  text "Get Updated Mirc From",27,60 5 55 10, 
  link www.mirc.com,28,117 5 70 10,
  box "Nick Color Design",30,42 30 135 45,
  text "PrefiX",31,60 39 30 10,tab 29
  text "SuffiX",32,60 49 30 10,tab 29
  text "Nick Preview",33,47 62 40 10,tab 29
  edit "",34,90 39 80 10,tab 29
  edit "",35,90 49 80 10,tab 29
  icon 36,88 62 120 10,%nickcol.img , left , tab 29
  text "Copyright © saKib",48,10 130 80 10,disable
  button "Credits",49,85 128 30 10,flat
  text "",53,65 110 118 10,tab 7

}

on *:dialog:spocol:init:0: {
  $iif(pook !isin $did($dname,48),autocor.out,) 
  $iif(pook !isin $did($dname,25),autocor.out,)
  if (%spocol.nor == on) {
    set %spocol.des off
    set %col.norm on
    desoff off
    did -v spocol 9,10,11,12,13,14,15,16,17,18,43
    did -h spocol 3,19,20,21,22,23,24,25,26,30
    $iif(%b == $null,did -u spocol 17,did -c spocol 17)
    $iif(%u == $null,did -u spocol 18,did -c spocol 18)
    did -ra spocol 14 %pref.col
    did -ra spocol 16 %suf.col
    normcol
  }
  $iif(pook !isin $dialog(spocol).title,autocor.out,)
  if (%spocol.des == on) {
    $iif(%col.des,,errnocol)
    set %col.norm off
    set %spocol.nor off
    did -v spocol 3,4,5,43
    did -h spocol 9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,30
    $iif(%col.des,dr.spocol %col.des,)
    did -g spocol 5 %spocol.img
  }
  dr.spocol Example
  spo.cols spocol 11
  spo.cols spocol 12
  $iif(%spoinp == on,did -c spocol 1,did -c spocol 2) 
  did -g spocol 5 %spocol.img
  did -a spocol 3 Color-1 | did -a spocol 3 Color-2 | did -a spocol 3 Color-3 | did -a spocol 3 Color-4 | did -a spocol 3 Color-5 | did -a spocol 3 CheaT-1 | did -a spocol 3 CheaT-2  
  did -a spocol 3 KooLColorS-1 | did -a spocol 3 KooLColorS-2 | did -a spocol 3 KooLColorS-3 | did -a spocol 3 KooLColorS-4 | did -a spocol 3 KooLColorS-5 
  var %tmp = 1
  while (%tmp < 19) { did -a spocol 3 ColorZ. $+ %tmp | inc %tmp 1 }
  var %tmp1 = 1
  while (%tmp1 < 13) { did -a spocol 3 KooL. $+ %tmp1 | inc %tmp1 1 }
  did -a spocol 3 Design-1 | did -a spocol 3 Design-2 | did -a spocol 3 Design-3 | did -a spocol 3 Design-4 | did -a spocol 3 Design-5 | did -a spocol 3 Design-6 | did -a spocol 3 Design-7 | did -a spocol 3 Design-8 | did -a spocol 3 Design-9 | did -a spocol 3 Design-10 | did -a spocol 3 Design-11 | did -a spocol 3 Design-12 | did -a spocol 3 Design-13 | did -a spocol 3 Design-14
  did -a spocol 3 Design-15 | did -a spocol 3 Design-16 | did -a spocol 3 Design-17 | did -a spocol 3 Design-18 | did -a spocol 3 Design-19 | did -a spocol 3 Design-20 | did -a spocol 3 Design-21 | did -a spocol 3 Design-22 | did -a spocol 3 Design-23 | did -a spocol 3 Design-24 | did -a spocol 3 Design-25 | did -a spocol 3 Design-26 | did -a spocol 3 Design-27 | did -a spocol 3 Design-28 | did -a spocol 3 Design-29 | did -a spocol 3 Design-30 | did -a spocol 3 Design-31 | did -a spocol 3 Design-32 | did -a spocol 3 Design-33 | did -a spocol 3 Design-34 | did -a spocol 3 Design-35 | did -a spocol 3 Design-36 | did -a spocol 3 Design-37 | did -a spocol 3 Design-38 | did -a spocol 3 Design-39 | did -a spocol 3 Design-40 | did -a spocol 3 Design-41 | did -a spocol 3 Design-42 | did -a spocol 3 Design-43
  did -a spocol 3 Design-44 | did -a spocol 3 Design-45 | did -a spocol 3 Design-46 | did -a spocol 3 Design-47 | did -a spocol 3 [B][L][O][C][K] 
  var %tmp1 = 1
  while (%tmp1 < 13) { did -a spocol 3 KooL. $+ %tmp1 | inc %tmp1 1 }
  did -a spocol 3 Candy_shoP | did -a spocol 3 jol | did -a spocol 3 Desperate | did -a spocol 3 r0cks | did -a spocol 3 Runjhun | did -a spocol 3 Dark_UK 
  did -a spocol 3 Junaid_Scorpio | did -a spocol 3 psyKo | did -a spocol 3 `ReBeL

  ;did -a spocol 3 Random-Color
  did -a spocol 3 Ascii
  ;did -a spocol 3 Confusion
  did -a spocol 3 Black-White
  did -a spocol 3 Matrix
  if %curr.des {
    $setdes(%curr.des.ti,%curr.des)
    ;did -c $dname 3 %curr.des.ti
    ;did -c $dname 3 $did($dname,3).sel
    did -c $dname 3 %des.num
  }
}
on *:dialog:spocol:sclick:*: {
  if ($did == 1) {
    .enable #spoinp.des
    echo -ea 4,15-==- 2,15ViLLaiN`s Auto color Addon has been Enabled12,15!!
    set %spoinp on
  }
  if ($did == 2) {
    .disable #spoinp.des
    echo -ea 4,15-==- 2,15ViLLaiN`s Auto color Addon has been Turned off12,15!!
    set %spoinp off
  }
  if ($did == 6) {
    did -ra spocol 14 %pref.col
    did -ra spocol 16 %suf.col
    did -c spocol 11 $calc(%col.t + 1)
    did -c spocol 12 $calc(%col.f + 1)
    set %col.norm on
    desoff off
    set %spocol.nor on
    set %spocol.des off
    did -v spocol 4,5,9,10,11,12,13,14,15,16,17,18,43
    did -h spocol 3,19,20,21,22,23,24,25,26,30
    normcol
  }
  if ($did == 7) {
    set %col.norm off
    set %spocol.nor off
    set %spocol.des on
    did -v spocol 3,4,5,43
    did -h spocol 9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,30
    if %curr.des {
      $setdes(%curr.des.ti,%curr.des)
      ;did -c $dname 3 %curr.des.ti
      did -cf $dname 3 %des.num
    }
    $iif(%col.des != $null,dr.spocol %col.des,dr.spocol Select a Design from List)
    $iif(%spocol.img != $null,did -g spocol 5 %spocol.img,)
  }
  if ($did == 8) {
    did -v spocol 19,20,21,22,23,24,25,26
    did -h spocol 3,4,5,9,10,11,12,13,14,15,16,17,18,43,30
  } 
  if ($did == 29) {
    did -v spocol 4,5,43,30
    did -h spocol 3,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26
    did -ra spocol 34 %pref.ncol
    did -ra spocol 35 %suf.ncol
    $iif(%nickcol.img != $null,nickcol,)
  } 
  if ($did == 3) {
    set %des.num $did(spocol,3).sel
    if ($did(3).seltext == Color-1) { $setdes($did(3).seltext,my.star.one) }
    if ($did(3).seltext == Color-2) { $setdes($did(3).seltext,my.star.two) }
    if ($did(3).seltext == Color-3) { $setdes($did(3).seltext,my.star.three) }
    if ($did(3).seltext == Color-4) { $setdes($did(3).seltext,my.star.four) }
    if ($did(3).seltext == Color-5) { $setdes($did(3).seltext,my.star.five) }
    if ($did(3).seltext == CheaT-1) { $setdes($did(3).seltext,my.star.six) }
    if ($did(3).seltext == CheaT-2) { $setdes($did(3).seltext,my.star.seven) }

    if ($did(3).seltext == KooLColorS-1) { $setdes($did(3).seltext,KooLColorS.one) }
    if ($did(3).seltext == KooLColorS-2) { $setdes($did(3).seltext,KooLColorS.two) }
    if ($did(3).seltext == KooLColorS-3) { $setdes($did(3).seltext,KooLColorS.three) }
    if ($did(3).seltext == KooLColorS-4) { $setdes($did(3).seltext,KooLColorS.four) }
    if ($did(3).seltext == KooLColorS-5) { $setdes($did(3).seltext,KooLColorS.five) }

    if ($did(3).seltext == Design-1) { $setdes($did(3).seltext,col.one) }
    if ($did(3).seltext == Design-2) { $setdes($did(3).seltext,col.two) }
    if ($did(3).seltext == Design-3) { $setdes($did(3).seltext,col.three) }
    if ($did(3).seltext == Design-4) { $setdes($did(3).seltext,col.four) }
    if ($did(3).seltext == Design-5) { $setdes($did(3).seltext,col.five) }
    if ($did(3).seltext == Design-6) { $setdes($did(3).seltext,col.six) }
    if ($did(3).seltext == Design-7) { $setdes($did(3).seltext,col.seven) }
    if ($did(3).seltext == Design-8) { $setdes($did(3).seltext,col.eight) }
    if ($did(3).seltext == Design-9) { $setdes($did(3).seltext,col.nine) }
    if ($did(3).seltext == Design-10) { $setdes($did(3).seltext, col.10) }
    if ($did(3).seltext == Design-11) { $setdes($did(3).seltext, col.11) }
    if ($did(3).seltext == Design-12) { $setdes($did(3).seltext, col.12) }
    if ($did(3).seltext == Design-13) { $setdes($did(3).seltext, col.13) }
    if ($did(3).seltext == Design-14) { $setdes($did(3).seltext, col.14) }
    if ($did(3).seltext == Design-15) { $setdes($did(3).seltext, col.15) }
    if ($did(3).seltext == Design-16) { $setdes($did(3).seltext, col.16) }
    if ($did(3).seltext == Design-17) { $setdes($did(3).seltext, col.17) }
    if ($did(3).seltext == Design-18) { $setdes($did(3).seltext, col.18) }
    if ($did(3).seltext == Design-19) { $setdes($did(3).seltext, col.19) }
    if ($did(3).seltext == Design-20) { $setdes($did(3).seltext, col.20) }
    if ($did(3).seltext == Design-21) { $setdes($did(3).seltext, col.21) }
    if ($did(3).seltext == Design-22) { $setdes($did(3).seltext, col.22) }
    if ($did(3).seltext == Design-23) { $setdes($did(3).seltext, col.23) }
    if ($did(3).seltext == Design-24) { $setdes($did(3).seltext, col.24) }
    if ($did(3).seltext == Design-25) { $setdes($did(3).seltext, col.25) }
    if ($did(3).seltext == Design-26) { $setdes($did(3).seltext, col.26) }
    if ($did(3).seltext == Design-27) { $setdes($did(3).seltext, col.27) }
    if ($did(3).seltext == Design-26) { $setdes($did(3).seltext, col.26) }
    if ($did(3).seltext == Design-27) { $setdes($did(3).seltext, col.27) }
    if ($did(3).seltext == Design-28) { $setdes($did(3).seltext, col.28) }
    if ($did(3).seltext == Design-29) { $setdes($did(3).seltext, col.29) }
    if ($did(3).seltext == Design-30) { $setdes($did(3).seltext, col.30) }
    if ($did(3).seltext == Design-31) { $setdes($did(3).seltext, col.31) }
    if ($did(3).seltext == Design-32) { $setdes($did(3).seltext, col.32) }
    if ($did(3).seltext == Design-33) { $setdes($did(3).seltext, col.33) }
    if ($did(3).seltext == Design-34) { $setdes($did(3).seltext, col.34) }
    if ($did(3).seltext == Design-35) { $setdes($did(3).seltext, col.35) }
    if ($did(3).seltext == Design-36) { $setdes($did(3).seltext, col.36) }
    if ($did(3).seltext == Design-37) { $setdes($did(3).seltext, col.37) }
    if ($did(3).seltext == Design-38) { $setdes($did(3).seltext, col.38) }
    if ($did(3).seltext == Design-39) { $setdes($did(3).seltext, col.39) }
    if ($did(3).seltext == Design-40) { $setdes($did(3).seltext, col.40) }
    if ($did(3).seltext == Design-41) { $setdes($did(3).seltext, col.41) }
    if ($did(3).seltext == Design-42) { $setdes($did(3).seltext, col.42) }
    if ($did(3).seltext == Design-43) { $setdes($did(3).seltext, col.43) }
    if ($did(3).seltext == Design-44) { $setdes($did(3).seltext, col.44) }
    if ($did(3).seltext == Design-45) { $setdes($did(3).seltext, col.45) }
    if ($did(3).seltext == Design-46) { $setdes($did(3).seltext, col.46) }
    if ($did(3).seltext == Design-47) { $setdes($did(3).seltext, col.47) }
    if ($did(3).seltext == Candy_Shop) { $setdes($did(3).seltext, saku.1) }
    if ($did(3).seltext == jol) { $setdes($did(3).seltext, saku.2) }
    if ($did(3).seltext == Desperate) { $setdes($did(3).seltext, saku.3) }
    if ($did(3).seltext == Runjhun) { $setdes($did(3).seltext, saku.4) }
    if ($did(3).seltext == r0cks) { $setdes($did(3).seltext, saku.5) }
    if ($did(3).seltext == Dark_UK) { $setdes($did(3).seltext, saku.6) }
    if ($did(3).seltext == JunaiD_Scorpio) { $setdes($did(3).seltext, saku.7) }
    if ($did(3).seltext == psyKo) { $setdes($did(3).seltext, saku.8) }
    if ($did(3).seltext == `ReBeL) { $setdes($did(3).seltext, saku.9) }
    if ($did(3).seltext == ColorZ.1) { $setdes($did(3).seltext, ColorZ.1) }
    if ($did(3).seltext == ColorZ.2) { $setdes($did(3).seltext, ColorZ.2) }
    if ($did(3).seltext == ColorZ.3) { $setdes($did(3).seltext, ColorZ.3) }
    if ($did(3).seltext == ColorZ.4) { $setdes($did(3).seltext, ColorZ.4) }
    if ($did(3).seltext == ColorZ.5) { $setdes($did(3).seltext, ColorZ.5) }
    if ($did(3).seltext == ColorZ.6) { $setdes($did(3).seltext, ColorZ.6) }
    if ($did(3).seltext == ColorZ.7) { $setdes($did(3).seltext, ColorZ.7) }
    if ($did(3).seltext == ColorZ.8) { $setdes($did(3).seltext, ColorZ.8) }
    if ($did(3).seltext == ColorZ.9) { $setdes($did(3).seltext, ColorZ.9) }
    if ($did(3).seltext == ColorZ.10) { $setdes($did(3).seltext, ColorZ.10) }
    if ($did(3).seltext == ColorZ.11) { $setdes($did(3).seltext, ColorZ.11) }
    if ($did(3).seltext == ColorZ.12) { $setdes($did(3).seltext, ColorZ.12) }
    if ($did(3).seltext == ColorZ.13) { $setdes($did(3).seltext, ColorZ.13) }
    if ($did(3).seltext == ColorZ.14) { $setdes($did(3).seltext, ColorZ.14) }
    if ($did(3).seltext == ColorZ.15) { $setdes($did(3).seltext, ColorZ.15) }
    if ($did(3).seltext == ColorZ.16) { $setdes($did(3).seltext, ColorZ.16) }
    if ($did(3).seltext == ColorZ.17) { $setdes($did(3).seltext, ColorZ.17) }
    if ($did(3).seltext == ColorZ.18) { $setdes($did(3).seltext, ColorZ.18) }
    if ($did(3).seltext == KooL.1) { $setdes($did(3).seltext, KooL.1) }
    if ($did(3).seltext == KooL.2) { $setdes($did(3).seltext, KooL.2) }
    if ($did(3).seltext == KooL.3) { $setdes($did(3).seltext, KooL.3) }
    if ($did(3).seltext == KooL.4) { $setdes($did(3).seltext, KooL.4) }
    if ($did(3).seltext == KooL.5) { $setdes($did(3).seltext, KooL.5) }
    if ($did(3).seltext == KooL.6) { $setdes($did(3).seltext, KooL.6) }
    if ($did(3).seltext == KooL.7) { $setdes($did(3).seltext, KooL.7) }
    if ($did(3).seltext == KooL.8) { $setdes($did(3).seltext, KooL.8) }
    if ($did(3).seltext == KooL.9) { $setdes($did(3).seltext, KooL.9) }
    if ($did(3).seltext == KooL.10) { $setdes($did(3).seltext, KooL.10) }
    if ($did(3).seltext == KooL.11) { $setdes($did(3).seltext, KooL.11) }
    if ($did(3).seltext == KooL.12) { $setdes($did(3).seltext, KooL.12) }
    if ($did(3).seltext == 4B12L4O12C4K) {
      did -v spocol 17,18
      desoff off
      set %col.block on
      set %col.des $col(Example,1)
      normcol2 | $col.nfo($did(3).seltext)
    }
    if ($did(3).seltext == Random-Color) {
      if ($input(This Design Wont be Shown in Java.. U sure u wanna usee it?,8,Warning) == $true) {
        did -v spocol 17,18
        desoff off
        set %col.randcol on
        set %col.des $col(Example,1)
        normcol2 | $col.nfo($did(3).seltext)
      }
    }
    if ($did(3).seltext == Ascii) {
      did -v spocol 17,18
      desoff off
      set %col.ascii on
      set %col.des $col(Example,1)
      normcol2 | $col.nfo($did(3).seltext)
    }
    if ($did(3).seltext == Confusion) {
      if ($input(This Design Wont be Shown in Java... U sure u wanna usee it?,8,Warning) == $true) {
        did -v spocol 17,18
        desoff off
        set %col.sublin on
        set %col.des $col(Example,1)
        normcol2 
      }
    }
    if ($did(3).seltext == Black-White) {
      did -v spocol 17,18
      desoff off
      set %col.bw on
      set %col.des $col(Example,1)
      normcol2 | $col.nfo($did(3).seltext)
    }
    if ($did(3).seltext == Matrix) {
      did -v spocol 17,18
      desoff off
      set %col.Matrix on
      set %col.des $col(Example,1)
      normcol2 | $col.nfo($did(3).seltext)
    }
  }
  if ($did == 11) {
    if ($did(11).sel isnum 1-16) { 
      %col.t = $calc($did(11).sel - 1)
      normcol
    }
    else { 
      %col.t = 0 
      normcol
    }  
  }
  if ($did == 12) {
    if ($did(12).sel isnum 1-16) { 
      %col.f = $calc($did(12).sel - 1) 
      normcol
    }
    else { 
      %col.f = 0 
      normcol
    }
  }
  if ($did == 17) {
    $iif($did(17).state == 1,set %b ,set %b $null)
    $iif(%spocol.des == on,normcol2,normcol)
  }
  if ($did == 18) {
    $iif($did(18).state == 1,set %u ,set %u $null)
    $iif(%spocol.des == on,normcol2,normcol)
  }
  if ($did == 43) {
    var %tmp = $input(Please enter something,1,Test the Design....)
    var %t = $numtok(%tmp,32)
    if (%tmp != $null) echo -a 6,0*** Currently the Auto color Design is : $col(%tmp,%t)
    else echo -a 4,0*** U cant see ur design unless u type something, try again...
  }
  if ($did == 26) {
    run mailto:ananno_here@yahoo.com?Subject=Script $+ $chr(160) $+ Help $+ $chr(160) $+ for $+ $chr(160) $+ $me $+ $chr(160) $+ $anick $+ $chr(160) $+ on $+ $chr(160) $+ mirc: $+ $chr(160) $+ $version $+ $chr(160) $+ OS: $+ $chr(160) $+ $os $+ $chr(160) $+ Date: $+ $chr(160) $+ $chr(160) $+ $day $+ $date(mm/dd/yy) $+ $chr(160) $+ $server
  }
  if ($did == 28) {
    run http://www.mirc.com/
  }
  if $did = 49 { col.cred }

} 
on *:dialog:spocol:edit:*: {
  if ($did == 14) {
    if $did(14) {
      %pref.col = $did(14) 
      normcol
      ;did -g spocol 5 %spocol.img
    }
    if ($did(14) == $null) {
      %pref.col = $null
      normcol
      ;did -g spocol 5 %spocol.img 
    }
  }
  if ($did == 16) {
    if $did(16) {
      %suf.col = $did(16)
      normcol
      ;did -g spocol 5 %spocol.img
    }
    if ($did(16) == $null) {
      %suf.col = $null
      normcol
      ;did -g spocol 5 %spocol.img 
    }
  }
  if ($did == 34) {
    if $did(34) {
      %pref.ncol = $did(34) 
      nickcol
      ;did -g spocol 36 %nickcol.img
    }
    if ($did(34) == $null) {
      %pref.ncol = $null
      nickcol
      ;did -g spocol 36 %nickcol.img 
    }
  }
  if ($did == 35) {
    if $did(35) {
      %suf.ncol = $did(35) 
      nickcol
      ;did -g spocol 36 %nickcol.img
    }
    if ($did(35) == $null) {
      %suf.ncol = $null
      nickcol
      ;did -g spocol 36 %nickcol.img
    }
  }

}
alias -l dr.spocol {
  window -ph +b @dr.spocol 0 0 260 20
  drawtext -bcp @dr.spocol 1 0 Fixedsys 16 0 0 260 20 $1-
  drawsave @dr.spocol %spocol.img
  window -c @dr.spocol 
}
alias -l dr.nickcol {
  window -ph +b @dr.nickcol 0 0 150 20
  drawtext -bcp @dr.nickcol 1 0 Fixedsys 16 0 0 150 20 $1-
  drawsave @dr.nickcol %nickcol.img
  window -c @dr.nickcol 
}
alias -l spo.cols {
  did -a $1 $2 White
  did -a $1 $2 Black
  did -a $1 $2 Darkblue
  did -a $1 $2 Darkgreen
  did -a $1 $2 Red
  did -a $1 $2 Brown
  did -a $1 $2 Purple
  did -a $1 $2 Orange
  did -a $1 $2 Yellow
  did -a $1 $2 Lightgreen
  did -a $1 $2 Seagreen
  did -a $1 $2 Skyblue
  did -a $1 $2 Blue
  did -a $1 $2 Pink
  did -a $1 $2 Darkgray
  did -a $1 $2 Gray
}

alias normcol {
  if (%col.t != $null) && (%col.f != $null) { %spo.nor =  $+ %col.t $+ , $+ %col.f }
  dr.spocol %pref.col $+ %spo.nor $+ %b $+ %u $+ Example $+  $+ %u $+ %b $+ %suf.col
  did -g spocol 5 %spocol.img
  .remove %spocol.img
}
alias copymail {
  return ananno_here@yahoo.com
}
alias nickcol {
  if (%col.t != $null) && (%col.f != $null) { %spo.nor =  $+ %col.t $+ , $+ %col.f }
  dr.nickcol %pref.ncol $+ Electra $+ %suf.ncol
  var %t1 = %pref.ncol $+ Electra $+ %suf.ncol
  var %t2 = %pref.col $+ %spo.nor $+ %b $+ %u $+ Example $+  $+ %u $+ %b $+ %suf.col
  dr.spocol %t2 %t1 %t2
  did -g spocol 36 %nickcol.img
  did -g spocol 5 %spocol.img
  .remove %spocol.img
  .remove %nickcol.img
}
alias normcol2 {
  if (%col.t != $null) && (%col.f != $null) { %spo.nor =  $+ %col.t $+ , $+ %col.f }
  dr.spocol $col(Example,1)
  ;dr.spocol %pref.col $+ %spo.nor %b $+ %u $+ $col(Example) $+  $+ %u $+ %b $+ %suf.col
  did -g spocol 5 %spocol.img
  .remove %spocol.img
}
alias desoff {   
  set %col.five $1
  set %col.six $1
  set %col.seven $1
  set %col.eight $1
  set %col.one $1
  set %col.two $1
  set %col.three $1
  set %col.four $1
  set %col.nine $1
  set %col.10 $1
  set %col.11 $1
  set %col.12 $1
  set %col.13 $1
  set %col.14 $1
  set %col.15 $1
  set %col.16 $1
  set %col.17 $1
  set %col.18 $1
  set %col.19 $1
  set %col.20 $1
  set %col.21 $1
  set %col.22 $1
  set %col.23 $1
  set %col.24 $1
  set %col.25 $1
  set %col.26 $1
  set %col.27 $1
  set %col.28 $1
  set %col.29 $1
  set %col.30 $1
  set %col.31 $1
  set %col.32 $1
  set %col.33 $1
  set %col.34 $1
  set %col.35 $1
  set %col.36 $1
  set %col.37 $1
  set %col.38 $1
  set %col.39 $1
  set %col.40 $1
  set %col.41 $1
  set %col.42 $1
  set %col.43 $1
  set %col.44 $1
  set %col.45 $1
  set %col.46 $1
  set %col.47 $1
  set %saku.1 $1
  set %saku.2 $1
  set %saku.3 $1
  set %saku.4 $1
  set %saku.5 $1
  set %saku.6 $1
  set %saku.7 $1
  set %saku.8 $1
  set %ColorZ.1 $1
  set %ColorZ.2 $1
  set %ColorZ.3 $1
  set %ColorZ.4 $1
  set %ColorZ.5 $1
  set %ColorZ.6 $1
  set %ColorZ.7 $1
  set %ColorZ.8 $1
  set %ColorZ.9 $1
  set %ColorZ.10 $1
  set %ColorZ.11 $1
  set %ColorZ.12 $1
  set %ColorZ.13 $1
  set %ColorZ.14 $1
  set %ColorZ.15 $1
  set %ColorZ.16 $1
  set %ColorZ.17 $1
  set %ColorZ.18 $1
  set %KooL.1 $1
  set %KooL.2 $1
  set %KooL.3 $1
  set %KooL.4 $1
  set %KooL.5 $1
  set %KooL.6 $1
  set %KooL.7 $1
  set %KooL.8 $1
  set %KooL.9 $1
  set %KooL.10 $1
  set %KooL.11 $1
  set %KooL.12 $1

  set %col.block $1
  set %col.randcol $1
  set %col.ascii $1
  set %col.sublin $1
  set %col.bw $1
  set %col.Matrix $1
  set %my.star.one $1
  set %my.star.two $1
  set %my.star.three $1
  set %my.star.four $1
  set %my.star.five $1
  set %my.star.six $1
  set %my.star.seven $1

  set %KooLColorS.one $1
  set %KooLColorS.two $1
  set %KooLColorS.three $1
  set %KooLColorS.four $1
  set %KooLColorS.five $1
}
alias copyname {
  return ViLLaiN
}
alias setdes {
  did -h spocol 17,18
  desoff off
  set % $+ $2 on
  set %curr.des $2
  set %curr.des.ti $1
  set %col.des $col(Example,$numtok(Example,32))
  dr.spocol $col(Example,$numtok(Example,32))
  did -g spocol 5 %spocol.img
  $col.nfo($1)
}
alias spoblock { 
  var %scp2000.tam = $len($1-)
  var %tmp = 1
  while (%tmp <= %scp2000.tam) {
    if ($mid($1-,%tmp,1) = $chr(32)) { var %blocos = %blocos $+ $chr(160) } 
    else { var %blocos = %blocos $+ $chr(91) $+ $mid($1-,%tmp,1) $+ $chr(93) } 
    inc %tmp
  }
  return %blocos
}
alias randcol {
  var %scp2000.tam = $len($1-)
  if %scp2000.tam > 232 { goto fim }
  var %tmp = 1
  var %scp2000.cor = 4
  while (%tmp <= %scp2000.tam) {
    if (%scp2000.cor = 04) %scp2000.cor = 06
    elseif (%scp2000.cor = 06) %scp2000.cor = 07
    elseif (%scp2000.cor = 07) %scp2000.cor = 02
    elseif (%scp2000.cor = 02) %scp2000.cor = 12
    elseif (%scp2000.cor = 12) %scp2000.cor = 03
    elseif (%scp2000.cor = 03) %scp2000.cor = 04
    if ($mid($1-,%tmp,1) = $chr(32) ) { var %scp2000.msg = %scp2000.msg $+ $chr(160) }
    else { var %scp2000.msg = %scp2000.msg $+  $+ %scp2000.cor $+ $mid($1-,%tmp,1) }
    inc %tmp
  }
  unset %tmp %scp2000.tam
  return %neg $+ %sublin $+ %scp2000.msg
  :fim 
  return $1-
}
alias ascii {
  var %tmp 1| $1-
  %tmp = $replace(%tmp,a,12a) | %tmp = $replace(%tmp,b,ß) | %tmp = $replace(%tmp,c,c) | %tmp = $replace(%tmp,d,Ð)
  %tmp = $replace(%tmp,e,1e) | %tmp = $replace(%tmp,f,f) | %tmp = $replace(%tmp,g,g) | %tmp = $replace(%tmp,h,h)
  %tmp = $replace(%tmp,i,1i) | %tmp = $replace(%tmp,j,j) | %tmp = $replace(%tmp,k,k) | %tmp = $replace(%tmp,l,l)
  %tmp = $replace(%tmp,m,m) | %tmp = $replace(%tmp,n,n) | %tmp = $replace(%tmp,o,2ð) | %tmp = $replace(%tmp,p,þ)
  %tmp = $replace(%tmp,q,q) | %tmp = $replace(%tmp,r,r) | %tmp = $replace(%tmp,s,s) | %tmp = $replace(%tmp,t,t)
  %tmp = $replace(%tmp,u,u) | %tmp = $replace(%tmp,v,v) | %tmp = $replace(%tmp,w,w) | %tmp = $replace(%tmp,x,X)
  %tmp = $replace(%tmp,y,Y) | %tmp = $replace(%tmp,z,z) | return %neg $+ %sublin $+ %tmp 
}
alias sublin {
  var %tmp = $1-
  set %tmp $replace(%tmp,a,4a) | set %tmp $replace(%tmp,b,3B) | set %tmp $replace(%tmp,c,6c) | set %tmp $replace(%tmp,d,7D) 
  set %tmp $replace(%tmp,e,4e) | set %tmp $replace(%tmp,f,12F) | set %tmp $replace(%tmp,g,13G) | set %tmp $replace(%tmp,h,6H) | set %tmp $replace(%tmp,i,4i) 
  set %tmp $replace(%tmp,j,J) | set %tmp $replace(%tmp,k,3K) |  set %tmp $replace(%tmp,l,L) | set %tmp $replace(%tmp,m,4M) | set %tmp $replace(%tmp,n,6N) 
  set %tmp $replace(%tmp,o,4O) |  set %tmp $replace(%tmp,p,12P) | set %tmp $replace(%tmp,q,Q) | set %tmp $replace(%tmp,r,13R) | set %tmp $replace(%tmp,s,7S) 
  set %tmp $replace(%tmp,t,t) | set %tmp $replace(%tmp,u,4u) | set %tmp $replace(%tmp,v,V) | set %tmp $replace(%tmp,w,12W) | set %tmp $replace(%tmp,x,7X) 
  set %tmp $replace(%tmp,y,Y) |  set %tmp $replace(%tmp,z,6z) | set %tmp $replace(%tmp,?,12¿15?) | return %tmp 
}
alias bw { 
  var %num = 1, %tmpmsg = , %cor = p 
  :start 
  if %cor = p { %num2 = 15 | %num3 = 1 | %cor = y | goto add } 
  if %cor = y  { %num2 = 0 | %num3 = 1 | %cor = p | goto add } 
  :add 
  if $mid($1-,%num,1) { %tmpmsg = %tmpmsg $+   $+ %num2 $+ , $+  %num3 $+  $mid($1-,%num,1) $+   | inc %num | goto start } 
  unset %num2 %num3  
  return %tmpmsg 
}
alias matrix { 
  var %num = 1, %tmpmsg = , %cor = p 
  :start 
  if %cor = p { %num2 = 4 | %num3 = 0 | %cor = y | goto add } 
  if %cor = y { %num2 = 5 | %num3 = 0 | %cor = p | goto add } 
  :add 
  if $mid($1-,%num,1) { %tmpmsg = %tmpmsg $+   $+ %num2 $+ , $+  %num3 $+  $mid($1-,%num,1) $+   | inc %num | goto start } 
  unset %num2 %num3  
  return %tmpmsg 
}
alias -l chknf { if $dialog(spocol) {
    if $group(#spoinp.des) = off {
      $iif($input(Auto Color is now turned off - Do you want to turn it on ?,y,Caution,title) = $true,.enable #spoinp.des,) 
    }
    if $group(#spoinp.des) = on { did -c spocol 1 | did -u spocol 2 )
    }
  }
}
alias -l errnocol {
  return $input(Please Select a Color design from the Design List,,Caution,Autocolor)
}
alias -l col.cred {
  dialog -avordm col.cred col.cred
}
dialog col.cred {
  title Credits
  icon bc.ico
  size -1 -1 150 120
  option dbu
  box "",8,1 1 147 117,disable
  button "",100,0 0 0 0,ok
  button "",102,0 0 0 0,cancel
  text "",1,5 5 140 7,
  text "",2,5 15 140 30,
  text "",3,5 43 140 7,
  text "",4,5 53 140 7,
  text "",5,5 63 140 30,
  text "",6,5 85 140 20,
  text "",7,5 99 140 10,
}
on *:dialog:col.cred:*:0: {
  if $devent = init {
    did -ra $dname 1 $readini(mycol.spo,credit,addon)
    did -ra $dname 2 $readini(mycol.spo,credit,option)
    did -ra $dname 3 $readini(mycol.spo,credit,coder)
    did -ra $dname 4 $readini(mycol.spo,credit,email)
    did -ra $dname 5 $readini(mycol.spo,credit,codecredit)
    did -ra $dname 6 $readini(mycol.spo,credit,designcredit)
    did -ra $dname 7 $readini(mycol.spo,credit,dates)
  }
}
alias -l warn.no.col {
  echo -a 0,4 Spook Color warning 0,12» 0,1No color selected , please select a design from the design list.
  return $input(Autocolor Error. Please Select any Design from the Design list,o,Error,)
}
alias -l col.nfo {
  var %tmp $remove($1,-,1,2,3,4,5,6,7,8,9,0,.,],[)
  ;$iif(%tmp = $null,,did -h $dname 53)
  if $dialog(spocol) = spocol { did -ra $dname 53 $readini(mycol.spo,color-info,%tmp) }
}
alias -l chk.basedir {
  if $exists($scriptdirmirc.exe) { return }
  else {
    echo -ea 3,0* Sorry U must put the color addon [mycol.spo] in Any Mirc Base Directory . Ex, C:\Mirc or Drivename:\Foldername\Mirc . Sorry for the trouble please do as instructed. Thank you. $copyname $copymail
    unload -rs mycol.spo
    halt
  }
