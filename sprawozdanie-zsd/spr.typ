#import "@preview/codly:1.3.0": *
#import "@preview/codly-languages:0.1.1": *
#import "@preview/diagraph:0.3.7": render

#set document(title: "Złożone struktury danych. Projekt", author: ("Bartłomiej Karkoszka", "Filip Stępień", "Rafał Grot"))
#set page(paper: "a4", margin: 2cm, numbering: "1")
#set text(lang: "pl", size: 11pt)
#set par(justify: true)
#set heading(numbering: "1.1")
#show table: set par(justify: false)

#show: codly-init.with()
#codly(languages: codly-languages)
#show figure.where(kind: raw): set block(breakable: true)
#show figure.where(kind: raw): set figure.caption(position: top)
#show figure.caption.where(kind: raw): it => block(sticky: true, it)

#let gui = csv("gen/gui.csv", row-type: dictionary).first()
#let header = csv("gen/header.csv", row-type: dictionary).first()
#let k = csv("gen/constants.csv", row-type: dictionary).first()
#let algorithms = csv("gen/algorithms.csv", row-type: dictionary)
#let key-sizes = algorithms.map(a => (a.name, a.key_sizes)).to-dict()
#let benchmark = csv("gen/benchmark.csv", row-type: dictionary)
#let largest = benchmark.filter(r => r.file == benchmark.last().file)

#align(center)[
  #text(size: 18pt)[Złożone struktury danych. Projekt]
  \
  Temat B4: szyfrowanie plików
  \
  Bartłomiej Karkoszka 094062, Filip Stępień 094117, Rafał Grot 094046
  \
  2026
]

= Temat

Tematem projektu jest szyfrowanie plików. Napisaliśmy desktopową aplikację File Crypto w Javie z interfejsem w JavaFX. Aplikacja ma trzy zakładki:

- Encrypt: wybrane pliki są pakowane do jednego archiwum ZIP, archiwum jest szyfrowane wybranym algorytmem i zapisywane jako plik `.enc`,
- Decrypt: plik `.enc` jest odszyfrowywany, a pliki z archiwum zapisywane do wybranego katalogu,
- Benchmark: porównanie szybkości algorytmów i tego, o ile rośnie plik po zaszyfrowaniu.

= Technologie

- Java
- JavaFX, ControlsFX, BootstrapFX, Ikonli
- Lombok
- Maven
- JUnit
- JCA z JDK

= Szyfrowanie

Aplikacja ma #algorithms.len() algorytmów. Szyfr Cezara i XOR są napisane ręcznie, pozostałe korzystają z JCA.

- Caesar Cipher: każdy bajt jest przesuwany o wartość klucza.
- XOR Cipher: XOR danych z kluczem powtarzanym w kółko.
- AES: tryb CBC z dopełnieniem (#raw(k.at("AESCryptor.TRANSFORMATION"))), klucz #key-sizes.at("AES") bit, losowy IV #k.at("AESCryptor.IV_SIZE") B zapisany przed szyfrogramem.
- AES-GCM: AES z uwierzytelnianiem, klucz #key-sizes.at("AES-GCM") bit, nonce #k.at("AESGCMCryptor.NONCE_SIZE") B, znacznik #k.at("AESGCMCryptor.TAG_SIZE_BITS") bit. Zły klucz albo zmieniony plik kończą się błędem odszyfrowania.
- ChaCha20-Poly1305: szyfr strumieniowy z uwierzytelnianiem, klucz #key-sizes.at("ChaCha20-Poly1305") bit, nonce #k.at("ChaCha20Cryptor.NONCE_SIZE") B.
- RSA-OAEP: szyfrowanie kluczem publicznym RSA #key-sizes.at("RSA-OAEP") bit, dane są dzielone na bloki.
- RSA-OAEP + AES-GCM: szyfrowanie hybrydowe. Przy każdym szyfrowaniu losowany jest klucz AES #k.at("RSAAESGCMCryptor.AES_KEY_SIZE_BITS") bit, dane szyfruje AES-GCM, a RSA-OAEP szyfruje tylko ten klucz.

Klucze symetryczne wpisuje się jako hex. Dla RSA aplikacja generuje parę kluczy. Klucz publiczny (X.509) zostaje w zakładce Encrypt, prywatny (PKCS\#8) wkleja się w zakładce Decrypt, oba jako hex.

= Struktury danych

== Plik .enc

Zaszyfrowany plik zaczyna się nagłówkiem z nazwą algorytmu, za nim są zaszyfrowane dane. Przy odszyfrowaniu wystarczy więc podać plik i klucz, algorytm aplikacja odczytuje z nagłówka.

#figure(
  table(
    columns: 2,
    [pole], [rozmiar],
    [magic #raw(header.magic)], [#header.magic_bytes B],
    [długość nazwy algorytmu (int)], [#header.length_field_bytes B],
    [nazwa algorytmu w UTF-8], [od 1 do #header.max_name_bytes B],
    [dane zaszyfrowane algorytmem], [reszta pliku],
  ),
  caption: [Nagłówek pliku `.enc`],
)

#let archive = algorithms.find(a => a.name == gui.asymmetric_algorithm)
Nagłówek pliku zaszyfrowanego algorytmem #archive.name (#archive.header_bytes B):

#align(center, raw(archive.header_hex))

Nagłówek zapisuje i odczytuje klasa `HeaderCryptor` (@header-code).

#let header-path = "../src/main/java/xyz/cursedman/filecrypto/cryptors/wrappers/HeaderCryptor.java"
#let header-lines = read(header-path).split("\n")
#let header-start = header-lines.position(l => l.contains("void writeHeader"))
#let read-start = header-lines.position(l => l.contains("Header readHeader"))
#let header-end = read-start + header-lines.slice(read-start).position(l => l.trim(at: end) == "    }")
#codly-range(header-start + 1, end: header-end + 1)
#figure(
  raw(read(header-path), lang: "java", block: true),
  caption: [Zapis i odczyt nagłówka w `HeaderCryptor.java`],
) <header-code>

Za nagłówkiem algorytmy zapisują:

- Caesar Cipher i XOR Cipher: tyle samo bajtów co dane,
- AES: IV i szyfrogram dopełniony do pełnego bloku,
- AES-GCM i ChaCha20-Poly1305: nonce, szyfrogram i znacznik,
- RSA-OAEP: kolejne bloki o długości klucza RSA,
- RSA-OAEP + AES-GCM: zaszyfrowany klucz AES, a po nim dane jak w AES-GCM.

Ile bajtów dochodzi przy każdym algorytmie, pokazuje @narzut.

== Archiwum ZIP

Kilka plików musi trafić do jednego pliku `.enc`, dlatego `ZipFileCryptor` przed szyfrowaniem pakuje je do tymczasowego archiwum ZIP, jeden wpis na plik. Szyfrowane jest całe archiwum jednym strumieniem, więc nagłówek i narzut algorytmu są w pliku tylko raz. Przy odszyfrowaniu archiwum jest najpierw zapisywane do pliku tymczasowego, bo `ZipFile` czyta spis plików z końca archiwum.

== Klasy szyfrów i kluczy

Każdy algorytm to podklasa abstrakcyjnej klasy `Cryptor` z metodami `encrypt` i `decrypt`, które czytają z `InputStream` i piszą do `OutputStream`. Dane są czytane porcjami: szyfr Cezara po #k.at("CaesarCryptor.BUFFER_SIZE") B, XOR po #k.at("XorCryptor.BUFFER_SIZE") B, AES-GCM i ChaCha20-Poly1305 po #k.at("AEADCryptor.BUFFER_SIZE") B. AES-GCM i ChaCha20-Poly1305 mają wspólną klasę bazową `AEADCryptor` z jedną pętlą szyfrowania. `HeaderCryptor` też jest `Cryptor`: zawiera wybrany szyfr i przed jego danymi dopisuje nagłówek (@cryptor-diagram).

#figure(render(read("gen/classes-Cryptor.dot"), width: 100%), caption: [Klasy szyfrów]) <cryptor-diagram>

Klucze to osobne klasy z interfejsem `CryptorKey`. Klucz RSA ma część publiczną i prywatną, każda może być pusta, bo do szyfrowania wystarczy publiczna, a do odszyfrowania prywatna (@key-diagram).

#figure(render(read("gen/classes-CryptorKey.dot"), width: 100%), caption: [Klasy kluczy]) <key-diagram>

Klucz tworzy `KeyCreator` danego algorytmu, z pól formularza albo losowo. Enum `CryptorAlgorithm` trzyma niezmienną mapę z algorytmu na jego `KeyCreator`. Wspólny kod dla AES i RSA jest w klasach `AESKeys` i `RSAKeys` (@keycreator-diagram).

#figure(render(read("gen/classes-KeyCreator.dot"), width: 100%), caption: [Klasy tworzące klucze]) <keycreator-diagram>

== Struktury w pamięci

- Lista plików do zaszyfrowania to `LinkedHashSet<File>` i `ObservableList<File>`. Zbiór pilnuje, żeby ten sam plik nie został dodany dwa razy, i zachowuje kolejność. Lista jest modelem tabeli w GUI, więc dodany plik od razu się w niej pokazuje.
- Formularz klucza jest budowany z listy pól `KeyInputField`, którą zwraca `KeyCreator`. Kontrolki są w `HashMap` z id pola na kontrolkę, a przed szyfrowaniem wartości są zbierane do `Map<String, String>`.
- W benchmarku wybrane algorytmy to `LinkedHashMap` z algorytmu na checkbox, w kolejności z enuma. Każdy pomiar to rekord `BenchmarkResult`, wyniki są w `ObservableList` pokazywanej w tabeli, a do wykresów są grupowane po algorytmie. Czasy powtórzeń są w tablicy `double[]`, mediana jest liczona z posortowanej kopii.
- Paski postępu benchmarku dostają stan przez `AtomicReference`. Wątek pomiaru nadpisuje ostatni stan, a wątek GUI pokazuje tylko najnowszy.

= Działanie aplikacji

== Szyfrowanie

Do tabeli dodano pliki #gui.files_to_encrypt, wybrano katalog wyjściowy i nazwę pliku. Dla #gui.symmetric_algorithm klucz wpisuje się w hex (@encrypt-symmetric).

#figure(image("gen/encrypt-symmetric.png"), caption: [Zakładka Encrypt, #gui.symmetric_algorithm]) <encrypt-symmetric>

Dla #gui.asymmetric_algorithm przycisk Generate tworzy parę kluczy (@encrypt-asymmetric). Pliki zaszyfrowano tym algorytmem (@encrypt-success).

#figure(image("gen/encrypt-asymmetric.png"), caption: [Zakładka Encrypt, #gui.asymmetric_algorithm po wygenerowaniu kluczy]) <encrypt-asymmetric>

#figure(image("gen/encrypt-success.png", width: 55%), caption: [Komunikat po zaszyfrowaniu]) <encrypt-success>

== Odszyfrowanie

W zakładce Decrypt wskazano plik `.enc`, katalog wyjściowy i klucz prywatny z zakładki Encrypt (@decrypt). Po odszyfrowaniu w katalogu są te same pliki (@decrypt-success). Klucz z innej pary RSA kończy się błędem (@decrypt-error).

#figure(image("gen/decrypt.png"), caption: [Zakładka Decrypt]) <decrypt>

#grid(
  columns: 2,
  gutter: 1em,
  align: horizon,
  [#figure(image("gen/decrypt-success.png"), caption: [Komunikat po odszyfrowaniu]) <decrypt-success>],
  [#figure(image("gen/decrypt-error.png"), caption: [Komunikat przy złym kluczu]) <decrypt-error>],
)

= Pomiary <pomiary>

Pomiar zrobiono w zakładce Benchmark dla wszystkich algorytmów (@benchmark-results). Pliki z losowymi danymi o rozmiarach #gui.benchmark_sizes_mb MB utworzył przycisk Generate test files. Liczba powtórzeń: #gui.benchmark_repetitions, czas to mediana z powtórzeń. Mierzony jest sam algorytm, bez nagłówka i ZIP. Komputer: #gui.cpu, #gui.processors wątków, JVM #gui.jvm_version.

#figure(image("gen/benchmark-results.png"), caption: [Zakładka Benchmark po pomiarze]) <benchmark-results>

#figure(image("gen/chart-throughput.png"), caption: [Średnia przepustowość])

#figure(image("gen/chart-time-vs-size.png"), caption: [Czas szyfrowania względem rozmiaru pliku])

#figure(image("gen/chart-size-overhead.png"), caption: [Narzut rozmiaru po zaszyfrowaniu])

#figure(
  table(
    columns: 5,
    [algorytm], [szyfrowanie MB/s], [odszyfrowanie MB/s], [narzut], [narzut %],
    ..largest.map(r => (r.algorithm, r.encrypt_mb_s, r.decrypt_mb_s, r.overhead_bytes + " B", r.overhead_percent)).flatten(),
  ),
  caption: [Wyniki dla pliku #largest.first().file],
) <narzut>
