# File Crypto

Desktopowa aplikacja do szyfrowania plików: Java, JavaFX, Maven, Lombok. Projekt na studia, przedmiot
Złożone struktury danych, temat B4 (szyfrowanie plików). Praca w trzy osoby: Bartłomiej Karkoszka,
Filip Stępień, Rafał Grot.

## Wymagania z zajęć

- Ocena z laboratorium i projektu to wysłany projekt i raport.
- Na zajęciach prowadzący pyta, jakich struktur danych użyto i jakie jest szyfrowanie.
- Technologie dowolne.
- Projekt kończy się prezentacją.

## Gdzie co jest

- `src/main/java/xyz/cursedman/filecrypto/cryptors`: szyfry, `HeaderCryptor` (nagłówek pliku `.enc`), `ZipFileCryptor` (pakowanie do ZIP).
- `src/main/java/xyz/cursedman/filecrypto/keys`: tworzenie kluczy i pola formularza klucza.
- `src/main/java/xyz/cursedman/filecrypto/benchmark`: pomiary algorytmów i eksport csv.
- `src/main/java/xyz/cursedman/filecrypto/controllers`, `controls`: GUI, widoki FXML w `src/main/resources`.
- `src/test/java`: testy JUnit.
- `sprawozdanie-zsd/`: sprawozdanie na Złożone struktury danych.
  - `spr.typ` to źródło w Typst, `spr.pdf` to wynik.
  - `src/ReportData.java` zbiera dane z programu do `gen/` bez GUI: algorytmy i rozmiary kluczy, nagłówki przez `HeaderCryptor`, stałe przez refleksję i diagramy klas jako pliki Graphviz `.dot` (dziedziczenie, interfejsy, kompozycja).
  - `src/Gui.java` uruchamia aplikację i klika w niej jak użytkownik: szyfruje pliki AES-GCM i RSA-OAEP + AES-GCM, odszyfrowuje dobrym i złym kluczem, puszcza benchmark. Zapisuje zrzuty okna, komunikatów i wykresów oraz `benchmark.csv` z tego samego pomiaru, więc tabela i wykresy w sprawozdaniu są z jednej serii.
  - `gen/` jest generowany i jest w gitignore.
- `sprawozdanie/`: starsze sprawozdanie w LaTeX, nieaktualne, opisuje tylko Cezara, XOR i AES.

## Uruchamianie

Nix flake (`nix develop` albo direnv) daje JDK, Lomboka i biblioteki natywne JavaFX.

- `./mvnw javafx:run`: uruchomienie aplikacji.
- `./mvnw test`: testy.

W `sprawozdanie-zsd/`:

- `task data`: algorytmy, nagłówki, stałe i diagramy klas, kilka sekund.
- `task gui`: zrzuty i pomiary. Otwiera okno aplikacji, potrzebny jest ekran. Trwa kilka minut,
  najdłużej odszyfrowanie RSA-OAEP w benchmarku.
- `task report`: budowa `spr.pdf`.

## Zasady dla kodu

- Mało kodu, kanoniczne użycie bibliotek, wartości domyślne zamiast własnej konfiguracji.
- Stringi i nazwy po angielsku.
- Bez komentarzy w kodzie. Wyjątek: nieoczywiste dlaczego, którego nie da się wyrazić w kodzie.
- Nazwy mówią, co kod robi.
- Konfiguracja w jednym miejscu, w kodzie: stałe na górze pliku, np. szyfrowane pliki, algorytmy, rozmiary plików
  i liczba powtórzeń pomiarów w `Gui.java`. Przy poprawkach sprawozdania dawać na chwilę mały pomiar
  (`"1"` MB, jedno powtórzenie, około 30 s), pełne rozmiary dopiero na koniec. Taskfile to nazwa, opis w kilku słowach i jedna komenda.
- Liczenie osobno od zapisu: funkcje liczące zwracają dane, zapis plików w jednym miejscu.
- Wszystkie liczby, które trafiają do sprawozdania, program zapisuje do plików w `gen/`.
  Nic nie wpisywać do sprawozdania na sztywno.
- Maszyna ma 15 GiB RAM. Każda JVM dostaje `-Xmx`, nie uruchamiać kilku buildów ani pomiarów naraz.

## Zasady dla sprawozdania (`sprawozdanie-zsd/spr.typ`)

- Rozdziały odpowiadają temu, o co pyta prowadzący: temat, technologie, szyfrowanie, działanie aplikacji
  (zrzuty), struktury danych, pomiary (zrzuty, wykresy aplikacji, tabela).
- To ma być zwykłe sprawozdanie z projektu, napisane tak, jakby pisał je zespół: opis aplikacji, szyfrowania
  i struktur danych własnymi słowami, zrzuty, wykresy. Żadnych zrzutów danych z refleksji, długich tabel
  ani całych plików kodu, których nikt nie przeczyta.
- Same fakty krótkimi zdaniami. Bez interpretacji, wstępów, wniosków i podsumowań.
- Technologie to zwykła lista nazw, bez wersji. Wersje są w `pom.xml`, nie powielać ich w sprawozdaniu.
- Język jak u studenta: krótkie zwykłe zdania. Bez pogrubień i kursywy w zdaniach, bez myślników i pauz.
- Liczby z plików `gen/*.csv` przez `csv(...)`. Brak klucza w `gen/constants.csv` przerywa kompilację,
  więc zmiana nazwy stałej od razu wychodzi.
- Kod przez codly z numerami linii: cały plik przez `read(...)` i `codly-range` z prawdziwymi numerami linii.
  Pliki źródłowe mają końce linii CRLF, porównania linii przez `trim(at: end)`.
- Hierarchia klas jako diagram: `render(read("gen/classes-<klasa>.dot"), width: 100%)` z diagraph.
- Minimalny Typst: `table`, `figure`, `image`, `csv`, `read`. Bez własnych funkcji, regexów
  i formatowania na pokaz. Pakiety tylko codly, codly-languages i diagraph (te same wersje co w psk).
- Data w nagłówku jest wpisana na sztywno, bo nix ustawia SOURCE_DATE_EPOCH i `datetime.today()` daje 1980.
- Po zmianie kodu: `task data`, `task gui`, `task report`. Listy z opisem algorytmów i struktur
  w prozie trzeba wtedy przejrzeć ręcznie, bo nazwy klas i algorytmów są tam wpisane.

## Zasady dla tekstów

- Zwykłe zdania i proste listy z myślnikiem. Bez emoji, strzałek, pogrubień co drugie słowo, znaczków.

## Git

- Commitować tylko na prośbę właściciela repo.
- W commitach i opisach żadnych stopek o Claude ani "Generated with".
