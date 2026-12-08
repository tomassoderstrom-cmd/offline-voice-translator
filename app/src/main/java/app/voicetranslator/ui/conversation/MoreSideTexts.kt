package app.voicetranslator.ui.conversation

/*
 * Screen texts for the languages added after Swedish (2026-12-08), each in its own language.
 * Written by Claude, not yet checked by native speakers. Where a language inflects its language
 * names, the sentence says "in the language: X", so the name from Java's locale data fits as is.
 * The first group is heard by the shared Parakeet model, after each sentence; the second
 * (from "ar") has no speech recognition, so that person types.
 */
internal val moreSideTexts: Map<String, SideText> = mapOf(
    "cs" to SideText(
        speak = "Mluvit", translate = "Přeložit", listening = "Poslouchám… mluvte česky",
        othersTurn = "Mluví druhá osoba", translating = "Překládám…", speaking = "Přehrávám překlad",
        loading = "Připravuji…", idle = "Klepněte na Mluvit a začněte",
        howTo = { other -> "1. Klepněte na Mluvit a mluvte.\n" + "2. Udělejte pauzu nebo klepněte na Přeložit a telefon to řekne v jazyce: $other.\n" + "3. Druhá osoba odpoví. Není třeba klepat: telefon ji poslouchá hned potom.\n\n" + "Text se zobrazí, až domluvíte, ne během mluvení." },
    ),
    "da" to SideText(
        speak = "Tal", translate = "Oversæt", listening = "Jeg lytter… tal dansk",
        othersTurn = "Den anden person taler", translating = "Oversætter…", speaking = "Afspiller oversættelsen",
        loading = "Gør klar…", idle = "Tryk på Tal for at begynde",
        howTo = { other -> "1. Tryk på Tal og tal.\n" + "2. Hold en pause, eller tryk på Oversæt, så siger telefonen det på $other.\n" + "3. Den anden person svarer. Du behøver ikke trykke: telefonen lytter til dem bagefter.\n\n" + "Teksten vises, når du er færdig med at tale, ikke mens du taler." },
    ),
    "el" to SideText(
        speak = "Μιλήστε", translate = "Μετάφραση", listening = "Ακούω… μιλήστε ελληνικά",
        othersTurn = "Μιλάει το άλλο άτομο", translating = "Μετάφραση…", speaking = "Αναπαραγωγή της μετάφρασης",
        loading = "Προετοιμασία…", idle = "Πατήστε Μιλήστε για να ξεκινήσετε",
        howTo = { other -> "1. Πατήστε Μιλήστε και μιλήστε.\n" + "2. Κάντε μια παύση ή πατήστε Μετάφραση και το τηλέφωνο θα το πει στη γλώσσα: $other.\n" + "3. Το άλλο άτομο απαντά. Δεν χρειάζεται να πατήσετε: το τηλέφωνο το ακούει στη συνέχεια.\n\n" + "Το κείμενο εμφανίζεται όταν τελειώσετε, όχι ενώ μιλάτε." },
    ),
    "fi" to SideText(
        speak = "Puhu", translate = "Käännä", listening = "Kuuntelen… puhu suomea",
        othersTurn = "Toinen henkilö puhuu", translating = "Käännetään…", speaking = "Toistetaan käännöstä",
        loading = "Valmistellaan…", idle = "Aloita napauttamalla Puhu",
        howTo = { other -> "1. Napauta Puhu ja puhu.\n" + "2. Pidä tauko tai napauta Käännä, niin puhelin sanoo sen kielellä: $other.\n" + "3. Toinen henkilö vastaa. Sinun ei tarvitse napauttaa: puhelin kuuntelee häntä seuraavaksi.\n\n" + "Teksti näkyy, kun olet puhunut loppuun, ei puhuessasi." },
    ),
    "hu" to SideText(
        speak = "Beszéd", translate = "Fordítás", listening = "Figyelek… beszéljen magyarul",
        othersTurn = "A másik személy beszél", translating = "Fordítás…", speaking = "A fordítás lejátszása",
        loading = "Előkészítés…", idle = "Koppintson a Beszéd gombra a kezdéshez",
        howTo = { other -> "1. Koppintson a Beszéd gombra, és beszéljen.\n" + "2. Tartson szünetet, vagy koppintson a Fordítás gombra, és a telefon elmondja ezen a nyelven: $other.\n" + "3. A másik személy válaszol. Nem kell koppintania: a telefon utána őt hallgatja.\n\n" + "A szöveg akkor jelenik meg, amikor befejezte, nem beszéd közben." },
    ),
    "it" to SideText(
        speak = "Parla", translate = "Traduci", listening = "Ti ascolto… parla in italiano",
        othersTurn = "Sta parlando l'altra persona", translating = "Traduzione…", speaking = "Riproduzione della traduzione",
        loading = "Preparazione…", idle = "Tocca Parla per iniziare",
        howTo = { other -> "1. Tocca Parla e parla.\n" + "2. Fai una pausa, o tocca Traduci, e il telefono lo dirà in $other.\n" + "3. L'altra persona risponde. Non serve toccare: il telefono ascolta lei subito dopo.\n\n" + "Il testo appare quando hai finito di parlare, non mentre parli." },
    ),
    "lt" to SideText(
        speak = "Kalbėti", translate = "Versti", listening = "Klausau… kalbėkite lietuviškai",
        othersTurn = "Kalba kitas žmogus", translating = "Verčiama…", speaking = "Leidžiamas vertimas",
        loading = "Ruošiamasi…", idle = "Bakstelėkite Kalbėti, kad pradėtumėte",
        howTo = { other -> "1. Bakstelėkite Kalbėti ir kalbėkite.\n" + "2. Padarykite pauzę arba bakstelėkite Versti, ir telefonas tai pasakys šia kalba: $other.\n" + "3. Kitas žmogus atsako. Nereikia bakstelėti: telefonas po to klausosi jo.\n\n" + "Tekstas pasirodo, kai baigiate kalbėti, o ne kalbant." },
    ),
    "lv" to SideText(
        speak = "Runāt", translate = "Tulkot", listening = "Klausos… runājiet latviski",
        othersTurn = "Runā otra persona", translating = "Tulko…", speaking = "Atskaņo tulkojumu",
        loading = "Sagatavo…", idle = "Pieskarieties Runāt, lai sāktu",
        howTo = { other -> "1. Pieskarieties Runāt un runājiet.\n" + "2. Ieturiet pauzi vai pieskarieties Tulkot, un tālrunis to pateiks šajā valodā: $other.\n" + "3. Otra persona atbild. Nav jāpieskaras: tālrunis pēc tam klausās viņu.\n\n" + "Teksts parādās, kad esat beidzis runāt, nevis runājot." },
    ),
    "nl" to SideText(
        speak = "Spreek", translate = "Vertaal", listening = "Ik luister… spreek Nederlands",
        othersTurn = "De ander is aan het woord", translating = "Bezig met vertalen…", speaking = "De vertaling wordt afgespeeld",
        loading = "Even voorbereiden…", idle = "Tik op Spreek om te beginnen",
        howTo = { other -> "1. Tik op Spreek en praat.\n" + "2. Pauzeer, of tik op Vertaal, en de telefoon zegt het in het $other.\n" + "3. De ander antwoordt. Tikken is niet nodig: de telefoon luistert daarna naar hen.\n\n" + "De tekst verschijnt als je klaar bent met praten, niet terwijl je praat." },
    ),
    "pl" to SideText(
        speak = "Mów", translate = "Tłumacz", listening = "Słucham… mów po polsku",
        othersTurn = "Mówi druga osoba", translating = "Tłumaczenie…", speaking = "Odtwarzanie tłumaczenia",
        loading = "Przygotowywanie…", idle = "Dotknij Mów, aby zacząć",
        howTo = { other -> "1. Dotknij Mów i mów.\n" + "2. Zrób pauzę lub dotknij Tłumacz, a telefon powie to w języku: $other.\n" + "3. Druga osoba odpowiada. Nie trzeba dotykać: telefon słucha jej zaraz potem.\n\n" + "Tekst pojawia się, gdy skończysz mówić, a nie w trakcie." },
    ),
    "pt" to SideText(
        speak = "Falar", translate = "Traduzir", listening = "Ouvindo… fale português",
        othersTurn = "A outra pessoa está falando", translating = "Traduzindo…", speaking = "Reproduzindo a tradução",
        loading = "Preparando…", idle = "Toque em Falar para começar",
        howTo = { other -> "1. Toque em Falar e fale.\n" + "2. Faça uma pausa, ou toque em Traduzir, e o telefone vai dizer em $other.\n" + "3. A outra pessoa responde. Não precisa tocar: o telefone a escuta em seguida.\n\n" + "O texto aparece quando você termina de falar, não enquanto fala." },
    ),
    "ro" to SideText(
        speak = "Vorbiți", translate = "Traduceți", listening = "Ascult… vorbiți în română",
        othersTurn = "Vorbește cealaltă persoană", translating = "Se traduce…", speaking = "Se redă traducerea",
        loading = "Se pregătește…", idle = "Atingeți Vorbiți pentru a începe",
        howTo = { other -> "1. Atingeți Vorbiți și vorbiți.\n" + "2. Faceți o pauză sau atingeți Traduceți, iar telefonul o va spune în limba: $other.\n" + "3. Cealaltă persoană răspunde. Nu trebuie să atingeți: telefonul o ascultă apoi.\n\n" + "Textul apare după ce terminați de vorbit, nu în timp ce vorbiți." },
    ),
    "sk" to SideText(
        speak = "Hovoriť", translate = "Preložiť", listening = "Počúvam… hovorte po slovensky",
        othersTurn = "Hovorí druhá osoba", translating = "Prekladám…", speaking = "Prehrávam preklad",
        loading = "Pripravujem…", idle = "Klepnutím na Hovoriť začnite",
        howTo = { other -> "1. Klepnite na Hovoriť a hovorte.\n" + "2. Urobte pauzu alebo klepnite na Preložiť a telefón to povie v jazyku: $other.\n" + "3. Druhá osoba odpovie. Netreba klepať: telefón ju počúva hneď potom.\n\n" + "Text sa zobrazí, keď dohovoríte, nie počas hovorenia." },
    ),
    "sl" to SideText(
        speak = "Govori", translate = "Prevedi", listening = "Poslušam… govorite slovensko",
        othersTurn = "Govori druga oseba", translating = "Prevajam…", speaking = "Predvajam prevod",
        loading = "Pripravljam…", idle = "Za začetek tapnite Govori",
        howTo = { other -> "1. Tapnite Govori in govorite.\n" + "2. Naredite premor ali tapnite Prevedi in telefon bo to povedal v jeziku: $other.\n" + "3. Druga oseba odgovori. Ni treba tapniti: telefon nato posluša njo.\n\n" + "Besedilo se prikaže, ko nehate govoriti, ne med govorjenjem." },
    ),
    "uk" to SideText(
        speak = "Говорити", translate = "Перекласти", listening = "Слухаю… говоріть українською",
        othersTurn = "Говорить інша людина", translating = "Перекладаю…", speaking = "Відтворюю переклад",
        loading = "Готуюся…", idle = "Натисніть Говорити, щоб почати",
        howTo = { other -> "1. Натисніть Говорити й говоріть.\n" + "2. Зробіть паузу або натисніть Перекласти, і телефон скаже це мовою: $other.\n" + "3. Інша людина відповідає. Натискати не потрібно: далі телефон слухає її.\n\n" + "Текст з’являється, коли ви закінчите говорити, а не під час мовлення." },
    ),
    "ar" to SideText(
        speak = "تحدث", translate = "ترجمة", listening = "أستمع… تحدث بالعربية",
        othersTurn = "الشخص الآخر يتحدث", translating = "جارٍ الترجمة…", speaking = "تشغيل الترجمة",
        loading = "جارٍ التحضير…", idle = "اضغط تحدث للبدء",
        howTo = { other -> "1. اضغط اكتب واكتب ما تريد قوله.\n" + "2. اضغط إرسال، وسيقوله الهاتف باللغة: $other.\n" + "3. يظهر رد الشخص الآخر هنا بالعربية." },
        write = "اكتب", send = "إرسال", idleWrite = "اضغط اكتب للبدء",
        howToWrite = { other -> "1. اضغط اكتب واكتب ما تريد قوله.\n" + "2. اضغط إرسال، وسيقوله الهاتف باللغة: $other.\n" + "3. يظهر رد الشخص الآخر هنا بالعربية." },
    ),
    "ca" to SideText(
        speak = "Parla", translate = "Tradueix", listening = "T'escolto… parla en català",
        othersTurn = "Parla l'altra persona", translating = "Traduint…", speaking = "Reproduint la traducció",
        loading = "Preparant…", idle = "Toca Parla per començar",
        howTo = { other -> "1. Toca Escriu i escriu el que vols dir.\n" + "2. Toca Envia, i el telèfon ho dirà en $other.\n" + "3. La resposta de l'altra persona apareix aquí, en català." },
        write = "Escriu", send = "Envia", idleWrite = "Toca Escriu per començar",
        howToWrite = { other -> "1. Toca Escriu i escriu el que vols dir.\n" + "2. Toca Envia, i el telèfon ho dirà en $other.\n" + "3. La resposta de l'altra persona apareix aquí, en català." },
    ),
    "fa" to SideText(
        speak = "صحبت", translate = "ترجمه", listening = "گوش می‌دهم… فارسی صحبت کنید",
        othersTurn = "فرد دیگر صحبت می‌کند", translating = "در حال ترجمه…", speaking = "پخش ترجمه",
        loading = "در حال آماده‌سازی…", idle = "برای شروع روی صحبت بزنید",
        howTo = { other -> "۱. روی نوشتن بزنید و آنچه می‌خواهید بگویید را بنویسید.\n" + "۲. روی ارسال بزنید تا تلفن آن را به این زبان بگوید: $other.\n" + "۳. پاسخ فرد دیگر اینجا به فارسی نمایش داده می‌شود." },
        write = "نوشتن", send = "ارسال", idleWrite = "برای شروع روی نوشتن بزنید",
        howToWrite = { other -> "۱. روی نوشتن بزنید و آنچه می‌خواهید بگویید را بنویسید.\n" + "۲. روی ارسال بزنید تا تلفن آن را به این زبان بگوید: $other.\n" + "۳. پاسخ فرد دیگر اینجا به فارسی نمایش داده می‌شود." },
    ),
    "hi" to SideText(
        speak = "बोलें", translate = "अनुवाद करें", listening = "सुन रहा हूँ… हिंदी में बोलें",
        othersTurn = "दूसरा व्यक्ति बोल रहा है", translating = "अनुवाद हो रहा है…", speaking = "अनुवाद चल रहा है",
        loading = "तैयारी हो रही है…", idle = "शुरू करने के लिए बोलें दबाएँ",
        howTo = { other -> "1. लिखें दबाएँ और जो कहना है वह लिखें।\n" + "2. भेजें दबाएँ, और फ़ोन इसे इस भाषा में बोलेगा: $other।\n" + "3. दूसरे व्यक्ति का जवाब यहाँ हिंदी में दिखेगा।" },
        write = "लिखें", send = "भेजें", idleWrite = "शुरू करने के लिए लिखें दबाएँ",
        howToWrite = { other -> "1. लिखें दबाएँ और जो कहना है वह लिखें।\n" + "2. भेजें दबाएँ, और फ़ोन इसे इस भाषा में बोलेगा: $other।\n" + "3. दूसरे व्यक्ति का जवाब यहाँ हिंदी में दिखेगा।" },
    ),
    "id" to SideText(
        speak = "Bicara", translate = "Terjemahkan", listening = "Mendengarkan… bicaralah dalam bahasa Indonesia",
        othersTurn = "Orang lain sedang berbicara", translating = "Menerjemahkan…", speaking = "Memutar terjemahan",
        loading = "Menyiapkan…", idle = "Ketuk Bicara untuk mulai",
        howTo = { other -> "1. Ketuk Tulis dan ketik yang ingin Anda katakan.\n" + "2. Ketuk Kirim, dan ponsel akan mengucapkannya dalam bahasa $other.\n" + "3. Jawaban orang lain muncul di sini dalam bahasa Indonesia." },
        write = "Tulis", send = "Kirim", idleWrite = "Ketuk Tulis untuk mulai",
        howToWrite = { other -> "1. Ketuk Tulis dan ketik yang ingin Anda katakan.\n" + "2. Ketuk Kirim, dan ponsel akan mengucapkannya dalam bahasa $other.\n" + "3. Jawaban orang lain muncul di sini dalam bahasa Indonesia." },
    ),
    "is" to SideText(
        speak = "Tala", translate = "Þýða", listening = "Ég hlusta… talaðu íslensku",
        othersTurn = "Hinn aðilinn talar", translating = "Þýði…", speaking = "Spila þýðinguna",
        loading = "Undirbý…", idle = "Ýttu á Tala til að byrja",
        howTo = { other -> "1. Ýttu á Skrifa og skrifaðu það sem þú vilt segja.\n" + "2. Ýttu á Senda og síminn segir það á tungumálinu: $other.\n" + "3. Svar hins aðilans birtist hér á íslensku." },
        write = "Skrifa", send = "Senda", idleWrite = "Ýttu á Skrifa til að byrja",
        howToWrite = { other -> "1. Ýttu á Skrifa og skrifaðu það sem þú vilt segja.\n" + "2. Ýttu á Senda og síminn segir það á tungumálinu: $other.\n" + "3. Svar hins aðilans birtist hér á íslensku." },
    ),
    "tr" to SideText(
        speak = "Konuş", translate = "Çevir", listening = "Dinliyorum… Türkçe konuşun",
        othersTurn = "Diğer kişi konuşuyor", translating = "Çevriliyor…", speaking = "Çeviri oynatılıyor",
        loading = "Hazırlanıyor…", idle = "Başlamak için Konuş'a dokunun",
        howTo = { other -> "1. Yaz'a dokunun ve söylemek istediğinizi yazın.\n" + "2. Gönder'e dokunun; telefon bunu şu dilde söyler: $other.\n" + "3. Diğer kişinin cevabı burada Türkçe olarak görünür." },
        write = "Yaz", send = "Gönder", idleWrite = "Başlamak için Yaz'a dokunun",
        howToWrite = { other -> "1. Yaz'a dokunun ve söylemek istediğinizi yazın.\n" + "2. Gönder'e dokunun; telefon bunu şu dilde söyler: $other.\n" + "3. Diğer kişinin cevabı burada Türkçe olarak görünür." },
    ),
    "vi" to SideText(
        speak = "Nói", translate = "Dịch", listening = "Đang nghe… hãy nói tiếng Việt",
        othersTurn = "Người kia đang nói", translating = "Đang dịch…", speaking = "Đang phát bản dịch",
        loading = "Đang chuẩn bị…", idle = "Chạm Nói để bắt đầu",
        howTo = { other -> "1. Chạm Viết và nhập điều bạn muốn nói.\n" + "2. Chạm Gửi, điện thoại sẽ nói bằng $other.\n" + "3. Câu trả lời của người kia hiện ở đây bằng tiếng Việt." },
        write = "Viết", send = "Gửi", idleWrite = "Chạm Viết để bắt đầu",
        howToWrite = { other -> "1. Chạm Viết và nhập điều bạn muốn nói.\n" + "2. Chạm Gửi, điện thoại sẽ nói bằng $other.\n" + "3. Câu trả lời của người kia hiện ở đây bằng tiếng Việt." },
    ),
)
