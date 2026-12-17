package com.dailyciney.service;

import com.dailyciney.model.*;
import com.dailyciney.repository.MovieRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Built-in starter catalog of worldwide theatrical releases, anchored to today's date.
 * <p>
 * Used when live sync is disabled ({@code dailyciney.sync.boot-live-sync=false}, e.g. tests/demo), and as an
 * offline fallback so the app is never empty when Wikipedia/Wikidata/TMDB cannot be reached. Once real
 * live data arrives the starter entries are retired again (live mode only).
 */
@Component
public class StarterCatalog {

    public static final String SOURCE = "GLOBAL_CATALOG";
    public static final List<String> LIVE_SOURCES = List.of("WIKIPEDIA_GLOBAL", "WIKIDATA_LIVE", "TMDB_GLOBAL");

    private final MovieRepository movieRepository;

    @Value("${dailyciney.sync.boot-live-sync:true}")
    private boolean liveMode;

    public StarterCatalog(MovieRepository movieRepository) {
        this.movieRepository = movieRepository;
    }

    /** Seeds the starter catalog. Returns the number of films added. */
    @Transactional
    public int seed() {
        List<Movie> catalog = buildCatalog(LocalDate.now());
        movieRepository.saveAll(catalog);
        return catalog.size();
    }

    /**
     * Seeds the starter catalog when there is no live (synced) data and no starter data yet, so the app is
     * never empty - e.g. on a first start without internet. Community submissions don't count as live data.
     */
    @Transactional
    public int seedIfNoLiveData() {
        if (movieRepository.countBySourceIn(LIVE_SOURCES) > 0 || movieRepository.countBySource(SOURCE) > 0) {
            return 0;
        }
        return seed();
    }

    /**
     * In live mode, removes the starter entries once real synced films exist,
     * so fictional demo titles never mix with real releases.
     */
    @Transactional
    public void retireIfLiveDataPresent() {
        if (liveMode && movieRepository.countBySourceIn(LIVE_SOURCES) > 0) {
            movieRepository.deleteBySource(SOURCE);
        }
    }

    private List<Movie> buildCatalog(LocalDate today) {
        return List.of(
                // === RELEASING TODAY ACROSS THE GLOBE ===
                buildMovie(today, "Monsoon Signal", "Monsoon Signal", "hi", "IN", "Drama, Mystery", 142,
                        "An air-traffic meteorologist in Mumbai intercepts a vanished flight's black-box frequency during a record cyclone.",
                        "Vikramaditya Motwane", "Vikrant Massey, Konkona Sen Sharma", 88.4, 8.1, 412,
                        List.of(
                                rel("IN", today, ReleaseType.THEATRICAL, "UA", "Pan-India theatrical release"),
                                rel("AE", today, ReleaseType.THEATRICAL, "PG15", "GCC cinemas"),
                                rel("GB", today, ReleaseType.THEATRICAL_LIMITED, "12A", "London & Manchester"),
                                rel("US", today.plusDays(3), ReleaseType.THEATRICAL_LIMITED, "NR", "Select cities")
                        )),
                buildMovie(today, "Glass Harbor", "ガラスの港", "ja", "JP", "Animation, Drama", 118,
                        "Two apprentice shipwrights in Nagasaki rebuild a century-old wooden ferry while uncovering letters from 1954.",
                        "Makoto Shinkai", "Kana Hanazawa, Ryunosuke Kamiki", 92.1, 8.4, 530,
                        List.of(
                                rel("JP", today, ReleaseType.THEATRICAL, "G", "Nationwide IMAX & standard"),
                                rel("TW", today.plusDays(7), ReleaseType.THEATRICAL, "0+", "Taiwan theatrical"),
                                rel("KR", today.plusDays(14), ReleaseType.THEATRICAL, "ALL", "South Korea theatrical"),
                                rel("US", today.plusDays(28), ReleaseType.THEATRICAL, "PG", "North America rollout")
                        )),
                buildMovie(today, "Lagos Express 04", "Lagos Express 04", "yo", "NG", "Thriller, Action", 126,
                        "A night-shift rail dispatcher races across Lagos when a diplomatic freight car disappears between Ikeja and Apapa.",
                        "Jade Osiberu", "Tobi Bakre, Bimbo Ademoye", 74.5, 7.8, 198,
                        List.of(
                                rel("NG", today, ReleaseType.THEATRICAL, "15", "Nationwide West Africa opening"),
                                rel("GH", today, ReleaseType.THEATRICAL, "15", "Accra & Kumasi"),
                                rel("KE", today.plusDays(5), ReleaseType.THEATRICAL, "16", "Nairobi circuit"),
                                rel("GB", today.plusDays(10), ReleaseType.THEATRICAL_LIMITED, "15", "UK diaspora screens")
                        )),
                buildMovie(today, "The Cartographer's Daughter", "La fille du cartographe", "fr", "FR", "History, Drama", 131,
                        "In 1793 Paris, a young engraver hides outlawed coastal charts inside opera librettos.",
                        "Céline Sciamma", "Noémie Merlant, Benoît Magimel", 79.2, 7.9, 285,
                        List.of(
                                rel("FR", today, ReleaseType.THEATRICAL, "TP", "450 screens across France"),
                                rel("BE", today, ReleaseType.THEATRICAL, "KT", "Belgium theatrical"),
                                rel("CH", today, ReleaseType.THEATRICAL, "12", "Romandy & Zurich"),
                                rel("CA", today.plusDays(12), ReleaseType.THEATRICAL_LIMITED, "G", "Quebec cinemas")
                        )),
                buildMovie(today, "Neon Meridian", "Neon Meridian", "en", "US", "Sci-Fi, Thriller", 138,
                        "An orbital relay engineer discovers a silent solar-sail vessel returning twenty years ahead of its trajectory.",
                        "Denis Villeneuve", "Rebecca Ferguson, Oscar Isaac", 97.6, 8.3, 1240,
                        List.of(
                                rel("US", today, ReleaseType.THEATRICAL, "PG-13", "Wide domestic & IMAX"),
                                rel("CA", today, ReleaseType.THEATRICAL, "PG", "Wide Canadian release"),
                                rel("GB", today, ReleaseType.THEATRICAL, "12A", "UK & Ireland"),
                                rel("AU", today, ReleaseType.THEATRICAL, "M", "Australia & NZ"),
                                rel("DE", today.plusDays(1), ReleaseType.THEATRICAL, "12", "Germany wide"),
                                rel("JP", today.plusDays(18), ReleaseType.THEATRICAL, "G", "Japan theatrical")
                        )),
                buildMovie(today, "Sertão Blue", "Azul do Sertão", "pt", "BR", "Drama, Music", 115,
                        "A travelling accordion tuner crosses Pernambuco searching for the studio tape of a forgotten baião quartet.",
                        "Kleber Mendonça Filho", "Wagner Moura, Maeve Jinkings", 69.0, 8.0, 164,
                        List.of(
                                rel("BR", today, ReleaseType.THEATRICAL, "12", "Brazil wide release"),
                                rel("PT", today.plusDays(6), ReleaseType.THEATRICAL_LIMITED, "M/12", "Lisbon & Porto"),
                                rel("AR", today.plusDays(14), ReleaseType.THEATRICAL_LIMITED, "13", "Buenos Aires")
                        )),
                buildMovie(today, "Kaveri Echoes", "காவேரி எதிரொலி", "ta", "IN", "Crime, Drama", 149,
                        "A retired river-police diver in Thanjavur is pulled into an underwater smuggling ring after drought exposes an old bridge.",
                        "Vetrimaaran", "Soori, Vijay Sethupathi", 82.7, 8.5, 340,
                        List.of(
                                rel("IN", today, ReleaseType.THEATRICAL, "UA", "Tamil Nadu, Kerala, Karnataka"),
                                rel("MY", today, ReleaseType.THEATRICAL, "P13", "Malaysia nationwide"),
                                rel("SG", today, ReleaseType.THEATRICAL, "PG13", "Singapore theatrical"),
                                rel("LK", today, ReleaseType.THEATRICAL, "PG", "Colombo & Jaffna")
                        )),
                buildMovie(today, "Midnight Sauna", "Yösauna", "fi", "FI", "Comedy, Drama", 104,
                        "Three estranged siblings inherit a lakeside smoke-sauna cooperative in Savonia that only opens after midnight.",
                        "Aki Kaurismäki", "Alma Pöysti, Jussi Vatanen", 61.3, 7.7, 118,
                        List.of(
                                rel("FI", today, ReleaseType.THEATRICAL, "K12", "Finland theatrical"),
                                rel("SE", today.plusDays(4), ReleaseType.THEATRICAL_LIMITED, "11", "Stockholm & Gothenburg"),
                                rel("DE", today.plusDays(19), ReleaseType.THEATRICAL_LIMITED, "12", "Arthouse circuit")
                        )),

                // === ALREADY RELEASED / CURRENTLY IN THEATRES ===
                buildMovie(today, "Seoul Frequency", "서울 주파수", "ko", "KR", "Mystery, Sci-Fi", 129,
                        "A late-night radio producer in Seoul begins receiving weather reports from the exact hour of her sister's disappearance.",
                        "Park Chan-wook", "Tang Wei, Park Hae-il", 91.5, 8.2, 890,
                        List.of(
                                rel("KR", today.minusDays(12), ReleaseType.THEATRICAL, "15", "Now in week 2"),
                                rel("TW", today.minusDays(5), ReleaseType.THEATRICAL, "12+", "Taiwan cinemas"),
                                rel("US", today, ReleaseType.THEATRICAL_LIMITED, "R", "New York & Los Angeles expansion"),
                                rel("GB", today.plusDays(9), ReleaseType.THEATRICAL_LIMITED, "15", "UK opening")
                        )),
                buildMovie(today, "Red Cedar", "Red Cedar", "en", "CA", "Adventure, Drama", 122,
                        "Wildfire lookouts in British Columbia form an unlikely bond while guarding a remote timber ridge.",
                        "Sarah Polley", "Claire Foy, Rooney Mara", 76.4, 7.6, 420,
                        List.of(
                                rel("CA", today.minusDays(18), ReleaseType.THEATRICAL, "PG", "Playing across Canada"),
                                rel("US", today.minusDays(14), ReleaseType.THEATRICAL, "PG-13", "North America theatrical"),
                                rel("AU", today.minusDays(4), ReleaseType.THEATRICAL, "M", "Australia theatrical")
                        )),
                buildMovie(today, "Deccan Express", "దక్కన్ ఎక్స్‌ప్రెస్", "te", "IN", "Action, Thriller", 156,
                        "An armoured bullion train crossing the Eastern Ghats becomes a moving fortress during a statewide blackout.",
                        "S. S. Rajamouli", "N. T. Rama Rao Jr., Mrunal Thakur", 95.0, 8.1, 1105,
                        List.of(
                                rel("IN", today.minusDays(9), ReleaseType.THEATRICAL, "UA", "Playing in Telugu, Hindi, Tamil, Malayalam"),
                                rel("US", today.minusDays(9), ReleaseType.THEATRICAL, "NR", "800+ US screens"),
                                rel("AE", today.minusDays(8), ReleaseType.THEATRICAL, "PG15", "UAE & Gulf"),
                                rel("JP", today.plusDays(25), ReleaseType.THEATRICAL, "PG12", "Japan dubbed & subbed")
                        )),
                buildMovie(today, "Algiers Nocturne", "ليل الجزائر", "ar", "DZ", "Drama, Noir", 112,
                        "A jazz saxophonist returns to Algiers to settle his father's record shop lease over one rainy weekend.",
                        "Merzak Allouache", "Lyna Khoudri, Dali Benssalah", 58.2, 7.9, 145,
                        List.of(
                                rel("DZ", today.minusDays(21), ReleaseType.THEATRICAL, "TP", "Algiers & Oran"),
                                rel("MA", today.minusDays(14), ReleaseType.THEATRICAL, "TP", "Casablanca & Rabat"),
                                rel("FR", today.minusDays(7), ReleaseType.THEATRICAL_LIMITED, "TP", "Paris & Lyon")
                        )),
                buildMovie(today, "Berlin Concrete", "Beton Berlin", "de", "DE", "Drama, Thriller", 119,
                        "A structural inspector uncovers decades-old falsified safety audits beneath a landmark transit hub.",
                        "Christian Petzold", "Paula Beer, Franz Rogowski", 73.1, 7.8, 310,
                        List.of(
                                rel("DE", today.minusDays(16), ReleaseType.THEATRICAL, "12", "Germany wide"),
                                rel("AT", today.minusDays(16), ReleaseType.THEATRICAL, "12", "Austria cinemas"),
                                rel("CH", today.minusDays(12), ReleaseType.THEATRICAL, "12", "Swiss theatrical")
                        )),
                buildMovie(today, "Oaxaca Sun", "Sol de Oaxaca", "es", "MX", "Drama, Family", 109,
                        "Three generations of indigo dyers prepare for a textile exhibition while negotiating the return of a prodigal son.",
                        "Alfonso Cuarón", "Yalitza Aparicio, Tenoch Huerta", 80.3, 8.0, 512,
                        List.of(
                                rel("MX", today.minusDays(11), ReleaseType.THEATRICAL, "B", "Mexico nationwide"),
                                rel("ES", today.minusDays(4), ReleaseType.THEATRICAL, "7", "Spain cinemas"),
                                rel("CO", today.minusDays(4), ReleaseType.THEATRICAL, "7", "Bogota & Medellin"),
                                rel("US", today.plusDays(6), ReleaseType.THEATRICAL_LIMITED, "PG-13", "Select US theatres")
                        )),
                buildMovie(today, "Harbour of Jade", "翡翠港", "zh", "HK", "Crime, Action", 124,
                        "A customs forensic accountant and a harbour pilot untangle a ghost-container syndicate in Victoria Harbour.",
                        "Soi Cheang", "Louis Koo, Tony Leung Chiu-wai", 86.2, 7.9, 640,
                        List.of(
                                rel("HK", today.minusDays(20), ReleaseType.THEATRICAL, "IIB", "Hong Kong & Macau"),
                                rel("CN", today.minusDays(19), ReleaseType.THEATRICAL, "NR", "Mainland China wide"),
                                rel("SG", today.minusDays(10), ReleaseType.THEATRICAL, "NC16", "Singapore"),
                                rel("MY", today.minusDays(10), ReleaseType.THEATRICAL, "18", "Malaysia")
                        )),
                buildMovie(today, "Cairo Horizon", "أفق القاهرة", "ar", "EG", "Romance, Drama", 117,
                        "Two architectural restorers working on opposite banks of the Nile cross paths during the restoration of a 1920s cinema.",
                        "Mohamed Diab", "Menna Shalaby, Karim Abdel Aziz", 66.8, 7.5, 210,
                        List.of(
                                rel("EG", today.minusDays(15), ReleaseType.THEATRICAL, "12+", "Egypt wide"),
                                rel("SA", today.minusDays(12), ReleaseType.THEATRICAL, "PG12", "Saudi Arabia cinemas"),
                                rel("AE", today.minusDays(12), ReleaseType.THEATRICAL, "PG13", "UAE cinemas")
                        )),
                buildMovie(today, "Bangkok Rain", "ฝนบางกอก", "th", "TH", "Horror, Mystery", 114,
                        "Sound engineers restoring a 1970s Bangkok theatre discover an uncredited reel whose audio alters everyone who hears it.",
                        "Banjong Pisanthanakun", "Nattapong Chartpong, Davika Hoorne", 78.9, 7.4, 390,
                        List.of(
                                rel("TH", today.minusDays(8), ReleaseType.THEATRICAL, "15+", "Thailand wide"),
                                rel("ID", today.minusDays(2), ReleaseType.THEATRICAL, "17+", "Indonesia cinemas"),
                                rel("VN", today.plusDays(4), ReleaseType.THEATRICAL, "T16", "Vietnam cinemas")
                        )),
                buildMovie(today, "Venetian Tide", "Marea Veneziana", "it", "IT", "Drama", 127,
                        "During an autumn acqua alta, a marine biologist and a gondolier race to protect a medieval archive.",
                        "Alice Rohrwacher", "Alba Rohrwacher, Luca Marinelli", 71.0, 7.8, 275,
                        List.of(
                                rel("IT", today.minusDays(25), ReleaseType.THEATRICAL, "T", "Italy theatrical"),
                                rel("FR", today.minusDays(6), ReleaseType.THEATRICAL_LIMITED, "TP", "France expansion"),
                                rel("ES", today.plusDays(8), ReleaseType.THEATRICAL_LIMITED, "7", "Madrid & Barcelona")
                        )),
                buildMovie(today, "Backwater Symphony", "കായൽ സിംഫണി", "ml", "IN", "Drama, Music", 136,
                        "A boat-builder in Alappuzha mentors a deaf percussionist preparing for the temple festival.",
                        "Lijo Jose Pellissery", "Fahadh Faasil, Urvashi", 79.4, 8.6, 480,
                        List.of(
                                rel("IN", today.minusDays(13), ReleaseType.THEATRICAL, "U", "Kerala & pan-South India"),
                                rel("AE", today.minusDays(10), ReleaseType.THEATRICAL, "PG", "GCC theatres"),
                                rel("GB", today.minusDays(6), ReleaseType.THEATRICAL_LIMITED, "PG", "UK cinemas")
                        )),
                buildMovie(today, "Nairobi Skyline", "Nairobi Skyline", "sw", "KE", "Drama, Thriller", 108,
                        "An investigative podcaster uncovers a zoning cover-up while tracking a missing urban planner in Nairobi.",
                        "Wanuri Kahiu", "Samantha Mugatsia, Eddy Kimani", 54.7, 7.6, 112,
                        List.of(
                                rel("KE", today.minusDays(10), ReleaseType.THEATRICAL, "16", "Kenya cinemas"),
                                rel("TZ", today.minusDays(5), ReleaseType.THEATRICAL, "16", "Dar es Salaam"),
                                rel("ZA", today.plusDays(3), ReleaseType.THEATRICAL_LIMITED, "13", "Johannesburg & Cape Town")
                        )),
                buildMovie(today, "Southern Cross", "Southern Cross", "en", "AU", "Sci-Fi, Adventure", 133,
                        "Radio astronomers in the Australian Outback decode a repeating pulse synchronized with Southern Hemisphere eclipses.",
                        "George Miller", "Anya Taylor-Joy, Chris Hemsworth", 90.2, 8.0, 960,
                        List.of(
                                rel("AU", today.minusDays(7), ReleaseType.THEATRICAL, "M", "Australia nationwide"),
                                rel("NZ", today.minusDays(7), ReleaseType.THEATRICAL, "M", "New Zealand nationwide"),
                                rel("GB", today.minusDays(3), ReleaseType.THEATRICAL, "12A", "UK theatrical"),
                                rel("US", today.plusDays(5), ReleaseType.THEATRICAL, "PG-13", "US wide opening")
                        )),

                // === WILL RELEASE / UPCOMING ===
                buildMovie(today, "Jakarta Midnight", "Tengah Malam Jakarta", "id", "ID", "Action, Martial Arts", 121,
                        "A former port security instructor defends a maritime museum neighborhood during a one-night syndicate siege.",
                        "Timo Tjahjanto", "Iko Uwais, Joe Taslim", 84.1, 0.0, 0,
                        List.of(
                                rel("ID", today.plusDays(2), ReleaseType.THEATRICAL, "17+", "Indonesia wide IMAX"),
                                rel("MY", today.plusDays(5), ReleaseType.THEATRICAL, "18", "Malaysia"),
                                rel("US", today.plusDays(21), ReleaseType.THEATRICAL_LIMITED, "R", "Select US markets")
                        )),
                buildMovie(today, "Andes Observatory", "Observatorio Andino", "es", "CL", "Documentary, Drama", 102,
                        "Astronomers and indigenous sky-watchers in the Atacama Desert document the last dark-sky corridor before a highway project.",
                        "Patricio Guzmán", "Ensemble Cast", 55.9, 0.0, 0,
                        List.of(
                                rel("CL", today.plusDays(4), ReleaseType.THEATRICAL, "TE", "Santiago & Valparaíso"),
                                rel("AR", today.plusDays(11), ReleaseType.THEATRICAL_LIMITED, "ATP", "Argentina"),
                                rel("FR", today.plusDays(30), ReleaseType.THEATRICAL_LIMITED, "TP", "Paris")
                        )),
                buildMovie(today, "Kyoto Paper Lantern", "京都の提灯", "ja", "JP", "Drama, Historical", 134,
                        "A master lantern maker in Gion must train an unlikely successor before the autumn equinox festival.",
                        "Hirokazu Kore-eda", "Sakura Ando, Koji Yakusho", 81.8, 0.0, 0,
                        List.of(
                                rel("JP", today.plusDays(5), ReleaseType.THEATRICAL, "G", "Japan wide"),
                                rel("KR", today.plusDays(19), ReleaseType.THEATRICAL, "12", "South Korea"),
                                rel("FR", today.plusDays(34), ReleaseType.THEATRICAL, "TP", "France"),
                                rel("US", today.plusDays(45), ReleaseType.THEATRICAL_LIMITED, "PG", "New York & LA")
                        )),
                buildMovie(today, "Bombay Noir 1978", "बॉम्बे नॉयर 1978", "hi", "IN", "Crime, Neo-Noir", 148,
                        "A jazz trumpeter and a dockyard photographer investigate a counterfeiting syndicate in late-1970s Colaba.",
                        "Sriram Raghavan", "Ranbir Kapoor, Tabu", 93.4, 0.0, 0,
                        List.of(
                                rel("IN", today.plusDays(6), ReleaseType.THEATRICAL, "UA", "India wide release"),
                                rel("US", today.plusDays(6), ReleaseType.THEATRICAL, "NR", "North America Hindi"),
                                rel("GB", today.plusDays(6), ReleaseType.THEATRICAL, "15", "UK wide"),
                                rel("AE", today.plusDays(5), ReleaseType.THEATRICAL, "PG15", "Early Gulf premiere")
                        )),
                buildMovie(today, "Madrid 03:00", "Madrid 03:00", "es", "ES", "Thriller, Mystery", 116,
                        "A subway maintenance supervisor finds an unscheduled train parked inside a decommissioned station beneath Chamberí.",
                        "Rodrigo Sorogoyen", "Luis Tosar, Bárbara Lennie", 75.3, 0.0, 0,
                        List.of(
                                rel("ES", today.plusDays(8), ReleaseType.THEATRICAL, "12", "Spain nationwide"),
                                rel("MX", today.plusDays(15), ReleaseType.THEATRICAL, "B15", "Mexico cinemas"),
                                rel("AR", today.plusDays(22), ReleaseType.THEATRICAL, "13", "Argentina")
                        )),
                buildMovie(today, "Stockholm Winter", "Stockholmsvinter", "sv", "SE", "Drama, Romance", 110,
                        "Two ferry crew members stranded by pack ice in the Stockholm archipelago spend four days restoring an old lighthouse.",
                        "Joachim Trier", "Renate Reinsve, Herbert Nordrum", 68.7, 0.0, 0,
                        List.of(
                                rel("SE", today.plusDays(9), ReleaseType.THEATRICAL, "11", "Sweden wide"),
                                rel("NO", today.plusDays(9), ReleaseType.THEATRICAL, "9", "Norway wide"),
                                rel("DK", today.plusDays(16), ReleaseType.THEATRICAL, "11", "Denmark")
                        )),
                buildMovie(today, "Cape Town Tide", "Cape Town Tide", "en", "ZA", "Adventure, Drama", 125,
                        "A team of kelp-forest conservationists battles an illegal deep-sea dredging operation off False Bay.",
                        "Neill Blomkamp", "Sharlto Copley, Nomzamo Mbatha", 72.4, 0.0, 0,
                        List.of(
                                rel("ZA", today.plusDays(12), ReleaseType.THEATRICAL, "13", "South Africa nationwide"),
                                rel("GB", today.plusDays(20), ReleaseType.THEATRICAL_LIMITED, "12A", "UK release"),
                                rel("US", today.plusDays(27), ReleaseType.THEATRICAL_LIMITED, "PG-13", "Select US markets")
                        )),
                buildMovie(today, "Warsaw Station", "Dworzec Warszawa", "pl", "PL", "Drama, Mystery", 120,
                        "A railway archivist pieces together the fate of a 1981 suitcase left in a Central Station locker.",
                        "Agnieszka Holland", "Tomasz Kot, Maja Ostaszewska", 64.0, 0.0, 0,
                        List.of(
                                rel("PL", today.plusDays(14), ReleaseType.THEATRICAL, "12", "Poland wide"),
                                rel("CZ", today.plusDays(21), ReleaseType.THEATRICAL_LIMITED, "12", "Prague & Brno"),
                                rel("DE", today.plusDays(28), ReleaseType.THEATRICAL_LIMITED, "12", "Germany arthouse")
                        )),
                buildMovie(today, "Manila Monsoon", "Habagat sa Maynila", "tl", "PH", "Drama, Thriller", 118,
                        "An emergency nurse and a jeepney driver navigate flooded Manila streets to deliver cold-chain medicine.",
                        "Brillante Mendoza", "Dolly de Leon, John Arcilla", 67.2, 0.0, 0,
                        List.of(
                                rel("PH", today.plusDays(15), ReleaseType.THEATRICAL, "PG", "Metro Manila & provinces"),
                                rel("SG", today.plusDays(22), ReleaseType.THEATRICAL_LIMITED, "PG13", "Singapore"),
                                rel("AE", today.plusDays(29), ReleaseType.THEATRICAL_LIMITED, "PG13", "Dubai & Abu Dhabi")
                        )),
                buildMovie(today, "Tehran Cinema Club", "باشگاه سینمای تهران", "fa", "IR", "Drama", 111,
                        "Students secretly restore a 16mm projector in a neighbourhood bookshop basement.",
                        "Asghar Farhadi", "Taraneh Alidoosti, Payman Maadi", 70.5, 0.0, 0,
                        List.of(
                                rel("IR", today.plusDays(18), ReleaseType.THEATRICAL, "PG", "Iran theatrical"),
                                rel("FR", today.plusDays(32), ReleaseType.THEATRICAL_LIMITED, "TP", "France festival/arthouse"),
                                rel("DE", today.plusDays(40), ReleaseType.THEATRICAL_LIMITED, "6", "Germany")
                        )),
                buildMovie(today, "Pampas Horizon", "Horizonte Pampeano", "es", "AR", "Western, Drama", 128,
                        "A rural veterinarian travels across La Pampa during an autumn locust swarm to reunite an estranged family.",
                        "Lucrecia Martel", "Ricardo Darín, Mercedes Morán", 74.0, 0.0, 0,
                        List.of(
                                rel("AR", today.plusDays(20), ReleaseType.THEATRICAL, "13", "Argentina nationwide"),
                                rel("UY", today.plusDays(20), ReleaseType.THEATRICAL, "12", "Uruguay"),
                                rel("ES", today.plusDays(35), ReleaseType.THEATRICAL_LIMITED, "12", "Spain")
                        )),
                buildMovie(today, "Aotearoa Winds", "Ngā Hau o Aotearoa", "en", "NZ", "Drama, Adventure", 119,
                        "A coastal search-and-rescue crew in Fiordland confronts a century-old maritime legend.",
                        "Taika Waititi", "Julian Dennison, Rachel House", 79.8, 0.0, 0,
                        List.of(
                                rel("NZ", today.plusDays(23), ReleaseType.THEATRICAL, "PG", "New Zealand wide"),
                                rel("AU", today.plusDays(23), ReleaseType.THEATRICAL, "PG", "Australia wide"),
                                rel("GB", today.plusDays(37), ReleaseType.THEATRICAL_LIMITED, "PG", "UK")
                        ))
        );
    }

    private Movie buildMovie(
            LocalDate today,
            String title,
            String originalTitle,
            String lang,
            String originCountry,
            String genres,
            int runtime,
            String overview,
            String director,
            String cast,
            double popularity,
            double voteAverage,
            int voteCount,
            List<CountryRelease> releases) {

        Movie movie = new Movie();
        movie.setTitle(title);
        movie.setOriginalTitle(originalTitle);
        movie.setOriginalLanguage(lang);
        movie.setOriginalLanguageName(CountryMetadata.languageName(lang));
        movie.setOriginCountries(originCountry);
        movie.setGenres(genres);
        movie.setRuntimeMinutes(runtime);
        movie.setOverview(overview);
        movie.setDirector(director);
        movie.setCastSummary(cast);
        movie.setPopularity(popularity);
        movie.setVoteAverage(voteAverage);
        movie.setVoteCount(voteCount);
        movie.setSource(SOURCE);
        movie.setLastSyncedAt(Instant.now());

        LocalDate earliest = releases.stream()
                .map(CountryRelease::getReleaseDate)
                .min(LocalDate::compareTo)
                .orElse(today);
        movie.setPrimaryReleaseDate(earliest);

        for (CountryRelease cr : releases) {
            movie.addCountryRelease(cr);
        }
        movie.setReleaseBucket(MovieStatusCalculator.calculateBucket(movie, today));
        return movie;
    }

    private CountryRelease rel(String countryCode, LocalDate date, ReleaseType type, String cert, String note) {
        String code = CountryMetadata.normalizeCountryCode(countryCode);
        CountryRelease cr = new CountryRelease();
        cr.setCountryCode(code);
        cr.setCountryName(CountryMetadata.countryName(code));
        cr.setContinent(CountryMetadata.continent(code));
        cr.setReleaseDate(date);
        cr.setReleaseType(type);
        cr.setCertification(cert);
        cr.setNote(note);
        return cr;
    }
}
