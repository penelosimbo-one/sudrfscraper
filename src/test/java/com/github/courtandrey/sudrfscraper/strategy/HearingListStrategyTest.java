package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Issue;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.Level;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.SearchPattern;
import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.StrategyName;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Field;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Instance;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.SearchRequest;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.CASArticle;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.CivilArticle;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.article.CriminalArticle;
import com.github.courtandrey.sudrfscraper.dump.model.Case;
import com.github.courtandrey.sudrfscraper.dump.model.LinkType;
import com.github.courtandrey.sudrfscraper.service.ConfigurationHelper;
import com.github.courtandrey.sudrfscraper.service.SoftStrictFilterer.SoftStrictMode;
import com.github.courtandrey.sudrfscraper.service.logger.SimpleLogger;
import com.sun.net.httpserver.HttpServer;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Offline: a local server plays a court. The page layout is copied from real courts, the people are made up. */
class HearingListStrategyTest {
    private static final String HEAD = "<html><head><meta charset=utf-8></head><body>"
            + "Список дел, назначенных к слушанию на 01.09.2026<table id=tablcont>"
            + "<tr><td>№</td><td>Номер дела</td><td>Время</td><td>Зал</td><td>Информация</td><td>Судья</td><td>Результат</td><td>Акты</td></tr>"
            + "<tr><td colspan=8><b>Уголовные дела - первая инстанция</b></td></tr>";
    private static final String INHERITANCE = "КАТЕГОРИЯ: Споры, связанные с наследственными отношениями → "
            + "Споры, связанные с наследованием имущества → иные, связанные с наследованием имущества "
            + "ИСТЕЦ(ЗАЯВИТЕЛЬ): Иванов ОТВЕТЧИК: Администрация";
    private static final String LOAN = "КАТЕГОРИЯ: Споры, связанные с имущественными правами → "
            + "Иски о взыскании сумм по договору займа ИСТЕЦ(ЗАЯВИТЕЛЬ): ООО Наследование имущества ОТВЕТЧИК: Петров";
    private volatile boolean cutFirstCard;
    private volatile boolean cutFirstList;
    private static volatile boolean severalBuildings;
    private static volatile boolean secondLayout;
    private static volatile String searchAnswer;
    private static final java.util.concurrent.atomic.AtomicInteger searches = new java.util.concurrent.atomic.AtomicInteger();
    private HttpServer server;
    private CourtConfiguration cc;

    @BeforeEach
    void startCourt() throws Exception {
        HearingListStrategy.retryPauseMs = 0;
        severalBuildings = false;
        secondLayout = false;
        searchAnswer = "Введите код с картинки";
        searches.set(0);
        SimpleLogger.initLogger();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", exchange -> {
            String query = URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
            byte[] body = page(query).getBytes(StandardCharsets.UTF_8);
            if (cutFirstCard && query.contains("name_op=case") || cutFirstList && query.contains("H_date=")) {
                if (query.contains("H_date=")) cutFirstList = false; else cutFirstCard = false;
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body, 0, 10);
                exchange.close();
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        cc = new CourtConfiguration();
        cc.setName("Тестовый районный суд");
        cc.setLevel(Level.DISTRICT);
        cc.setStrategyName(StrategyName.CAPTCHA_STRATEGY);
        cc.setSearchPattern(SearchPattern.PRIMARY_PATTERN);
        cc.setConnection(Connection.REQUEST);
        cc.setHasCaptcha(true);
        cc.setCaptchaCheckedOn(LocalDate.now().toString());
        cc.setWorkingUrl(new java.util.HashMap<>());
        cc.setVnkod("00RS0000");
        cc.setSearchString("http://127.0.0.1:" + server.getAddress().getPort());
        SearchRequest request = SearchRequest.getInstance();
        request.setArticle(null); // the request is one per process and refuses to change the field under an article
        request.setField(Field.CRIMINAL);
        request.setArticle(article(228, 0));
        request.setInstanceList(new Instance[]{Instance.FIRST});
        request.setResultDateFrom(LocalDate.of(2026, 9, 1));
        request.setResultDateTill(LocalDate.of(2026, 9, 2));
    }

    @AfterEach
    void stopCourt() {
        server.stop(0);
    }

    private static String page(String query) {
        if (severalBuildings && query.equals("name=sud_delo")) {
            return "<ul class='statUl'><li><a href='/modules.php?name=sud_delo&srv_num=1'>Здание 1</a></li>"
                    + "<li><a href='/modules.php?name=sud_delo&srv_num=2'>Здание 2</a></li></ul>";
        }
        if (secondLayout) return secondLayoutPage(query);
        if (query.contains("H_date=01.09.2026")) {
            return HEAD + row(1, "1540006&new=", "Иванов - ст.228 ч.2 УК РФ", false)
                    + row(2, "1540006&new=", "Петров - ст.228 ч.1 УК РФ", false)
                    + row(3, "1540006&new=", "Сидоров - ст.158 ч.1 УК РФ", false)
                    + row(4, "1540006&new=4", "Апелляция - ст.228 ч.1 УК РФ", false)
                    + row(5, "1540005&new=", INHERITANCE, true)
                    + row(6, "1540005&new=", LOAN, true)
                    + row(7, "5&new=5", INHERITANCE, true) + "</table>";
        }
        if (query.contains("H_date=02.09.2026")) return HEAD + row(1, "1540006&new=", "Иванов - ст.228 ч.2 УК РФ", true) + "</table>";
        if (query.contains("case_id=1&")) return card("02.09.2026", "Вынесен ПРИГОВОР");
        if (query.contains("case_id=2&")) return card("", "");
        if (query.contains("case_id=5&") || query.contains("case_id=6&")) return card("01.09.2026", "Иск УДОВЛЕТВОРЕН");
        if (query.contains("name_op=doc")) return "<html><body><div id=content><p>ПРИГОВОР</p></div></body></html>";
        searches.incrementAndGet();
        return "<html><body>" + searchAnswer + "</body></html>";
    }

    /** The layout of the courts that used to need Firefox: nine columns, other parameter names. */
    private static String secondLayoutPage(String query) {
        String server = query.contains("srv_num=2") ? "2" : "1";
        if (query.contains("H_date=01.09.2026")) {
            return HEAD.replace("Список дел,", "Список дел и материалов,") + (severalBuildings ? "<div class=other_link_serv>Здание [<a href='/modules.php?name=sud_delo'>Выбрать другой сервер</a>]</div>" : "")
                    + "<table>" + secondRow(server, "a", "1540006&_caseType=0&_new=0") + secondRow(server, "b", "1540006&_caseType=0&_new=4")
                    + secondRow(server, "c", "1540006&_caseType=50780001&_new=0") + "</table>";
        }
        if (query.contains("H_date=")) return "<div>На 02.09.2026 дел не назначено</div>";
        if (query.contains("_doc=1")) {
            return "<div id=tab_content_Document1><table><HTML><BODY><P>ПРИГОВОР именем</P></BODY></HTML></table></div>";
        }
        if (query.contains("name_op=case")) {
            return "<div id=tab_content_Case><table><tr><td>Уникальный идентификатор дела</td><td>00RS0000-01</td></tr>"
                    + "<tr><td>Дата рассмотрения дела</td><td>01.09.2026</td></tr>"
                    + "<tr><td>Результат рассмотрения по делу</td><td>Вынесен ПРИГОВОР</td></tr></table></div>"
                    + "<div id=tab_content_EventList><table><thead><tr><td>Наименование события</td><td>Дата события</td></tr></thead>"
                    + "<tr><td>Провозглашение приговора</td><td>01.09.2026</td></tr></table></div>"
                    + "<div id=tab_content_PersonList><table><thead><tr><td>Процессуальный статус лица, участвующего в деле</td>"
                    + "<td>Лицо, участвующее в деле (ФИО, наименование)</td><td>ОГРН / ОГРНИП</td></tr></thead>"
                    + "<tr><td>ПРОКУРОР</td><td>Петров</td><td>1027700000000</td></tr></table>"
                    + "<div class=block-mobile><table><tr><td>Лицо</td><td>Петров</td></tr></table></div></div>";
        }
        return "<html><body>Введите код с картинки</body></html>";
    }

    private static String secondRow(String server, String uid, String section) {
        String link = "/modules.php?name=sud_delo&name_op=case&_uid=" + uid + "&_deloId=" + section + "&srv_num=" + server;
        return "<tr><td>1.</td><td><a href='" + link + "'>1-" + uid + server + "/2026</a></td><td>10:00</td><td>Судебное заседание</td>"
                + "<td>зал</td><td>Иванов - ст.228 ч.2 УК РФ</td><td>Судья</td><td>Вынесен приговор</td><td><a href='" + link + "&_doc=1'>акт</a></td></tr>";
    }

    private static String row(int id, String section, String info, boolean withAct) {
        return "<tr><td>1.</td><td><a href='/modules.php?name=sud_delo&srv_num=1&name_op=case&case_id=" + id
                + "&case_uid=u&delo_id=" + section + "'><u>1-" + id + "/2026</u></a></td><td>10:00</td><td></td><td>" + info
                + "</td><td>Судья</td><td></td><td>" + (withAct
                ? "<a href='/modules.php?name=sud_delo&name_op=doc&number=9&delo_id=1540006'>акт</a>" : "") + "</td></tr>";
    }

    private static String card(String date, String result) {
        return "<html><head><meta charset=utf-8></head><body><div id=cont1><table>"
                + "<tr><td><b>Уникальный идентификатор дела</b></td><td>00RS0000-01-2026-000001-01</td></tr>"
                + "<tr><td><b>Дата поступления</b></td><td>03.08.2026</td></tr>"
                + "<tr><td><b>Дата рассмотрения</b></td><td>" + date + "</td></tr>"
                + "<tr><td><b>Результат рассмотрения</b></td><td>" + result + "</td></tr></table></div></body></html>";
    }

    private static CriminalArticle article(int number, int part) {
        CriminalArticle article = new CriminalArticle();
        article.setArticle(number);
        article.setPart(part);
        return article;
    }

    @Test
    void findsDecidedCaseWithItsTextWithoutTheSearchForm() {
        assertTrue(HearingListStrategy.isApplicable(cc, SearchRequest.getInstance(), null));
        HearingListStrategy strategy = new HearingListStrategy(cc);
        strategy.run();

        assertEquals(Issue.SUCCESS, cc.getIssue());
        assertEquals(1, strategy.getResultCases().size(), "undecided, other-article and appeal cases are left out");
        Case found = strategy.getResultCases().iterator().next();
        assertEquals("1-1/2026", found.getCaseNumber());
        assertEquals("03.08.2026", found.getEntryDate());
        assertEquals("02.09.2026", found.getResultDate());
        assertEquals("Вынесен ПРИГОВОР", found.getDecision());
        assertEquals("00RS0000-01-2026-000001-01", found.getCUI());
        assertTrue(found.getText().contains("ПРИГОВОР"));
        assertTrue(found.getLinks().containsKey(LinkType.TEXT), "the link is only in the second day's list");
    }

    @Test
    void matchesArticleTheWayTheSearchDoes() {
        Case _case = new Case();
        _case.setNames("Иванов - ст. 30 ч.3, ст.228.1 ч.4 п.г УК РФ");
        assertTrue(HearingListStrategy.matchesArticle(_case, article(228, 0), SoftStrictMode.SOFT_MODE));
        assertFalse(HearingListStrategy.matchesArticle(_case, article(228, 0), SoftStrictMode.STRICT_MODE));
        assertFalse(HearingListStrategy.matchesArticle(_case, article(228, 4), SoftStrictMode.SOFT_MODE));
        CriminalArticle sale = article(228, 4);
        sale.setSubArticle(1);
        assertTrue(HearingListStrategy.matchesArticle(_case, sale, SoftStrictMode.SOFT_MODE));
        assertFalse(HearingListStrategy.matchesArticle(_case, article(30, 1), SoftStrictMode.SOFT_MODE));
    }

    @Test
    void asksAgainForACardThatFailedOnce() {
        cutFirstCard = true;
        HearingListStrategy strategy = new HearingListStrategy(cc);
        strategy.run();

        assertFalse(cutFirstCard, "the failure did happen");
        assertEquals(1, strategy.getResultCases().size());
    }

    @Test
    void asksAgainForTheOnlyDayBeforeCallingAPerson() {
        SearchRequest.getInstance().setResultDateFrom(LocalDate.of(2026, 9, 2));
        cutFirstList = true;
        HearingListStrategy strategy = new HearingListStrategy(cc);
        strategy.run();

        assertFalse(cutFirstList, "the failure did happen");
        assertEquals(1, strategy.getResultCases().size());
    }

    @Test
    void findsCivilCasesByCategory() {
        SearchRequest.getInstance().setArticle(null);
        SearchRequest.getInstance().setField(Field.CIVIL);
        SearchRequest.getInstance().setArticle(new CivilArticle("Споры, связанные  с наследственными отношениями", ""));
        assertTrue(HearingListStrategy.isApplicable(cc, SearchRequest.getInstance(), null));
        HearingListStrategy strategy = new HearingListStrategy(cc);
        strategy.run();

        assertEquals(1, strategy.getResultCases().size(), "criminal, other-category and appeal cases are left out");
        assertEquals("1-5/2026", strategy.getResultCases().iterator().next().getCaseNumber());
    }

    @Test
    void readsTheSecondLayoutInAllBuildings() {
        cc.setSearchPattern(SearchPattern.VNKOD_PATTERN);
        secondLayout = true;
        severalBuildings = true;
        assertTrue(HearingListStrategy.isApplicable(cc, SearchRequest.getInstance(), null));
        HearingListStrategy strategy = new HearingListStrategy(cc);
        strategy.run();

        assertEquals(List.of("1-a1/2026", "1-a2/2026"),
                strategy.getResultCases().stream().map(Case::getCaseNumber).sorted().toList(), "appeals are left out");
        for (Case found : strategy.getResultCases()) {
            assertEquals("01.09.2026", found.getResultDate());
            assertEquals("Вынесен ПРИГОВОР", found.getDecision());
            assertEquals("Судья", found.getJudge());
            assertTrue(found.getText().contains("ПРИГОВОР именем"));
            assertEquals(1, found.getSteps().size(), "the table head is not a step");
            assertEquals("Провозглашение приговора", found.getSteps().get(0).getEventName());
            assertEquals(1, found.getSides().size(), "the table head is not a side");
            assertEquals("ПРОКУРОР", found.getSides().get(0).getSideType());
            assertEquals("1027700000000", found.getSides().get(0).getOGRN());
        }
    }

    @Test
    void tellsCasFromCivilWhereTheyShareASection() {
        String cas = "<table><tr><td>1.</td><td><a href='/m?name_op=case&_uid=u&_deloId=1540005&_caseType=0&_new=0'>2а-1/2026</a></td>"
                + "<td></td><td></td><td></td><td>Категория: 3.180 - Гл. 29 КАС РФ -> Об установлении</td><td></td><td></td><td></td></tr></table>";
        assertEquals(1, new HearingListParser(cc, Field.CAS).parse(Jsoup.parse(cas)).size());
        assertEquals(0, new HearingListParser(cc, Field.CIVIL).parse(Jsoup.parse(cas)).size());
        String civil = cas.replace("3.180", "2.060");
        assertEquals(0, new HearingListParser(cc, Field.CAS).parse(Jsoup.parse(civil)).size());
        assertEquals(1, new HearingListParser(cc, Field.CIVIL).parse(Jsoup.parse(civil)).size());
    }

    @Test
    void matchesCategoriesTheCourtCutShort() {
        String cut = "Категория: 2.060 - Споры, возникающие из трудовых правоотношений -> О возмещении ущерба, причиненного при исполнении... "
                + "-> по искам работодателей ИСТЕЦ(ЗАЯВИТЕЛЬ): Иванов";
        assertTrue(HearingListStrategy.matchesCategory(cut, "О возмещении ущерба, причиненного при исполнении трудовых обязанностей"));
        assertTrue(HearingListStrategy.matchesCategory(cut, "Споры, возникающие из трудовых правоотношений"));
        assertFalse(HearingListStrategy.matchesCategory(cut, "О возмещении ущерба от ДТП"));
    }

    @Test
    void searchesTheCategoryAndNotTheParties() {
        assertTrue(HearingListStrategy.matchesCategory(INHERITANCE, "Иные, связанные с наследованием имущества"));
        assertTrue(HearingListStrategy.matchesCategory(INHERITANCE, "наследств"));
        assertFalse(HearingListStrategy.matchesCategory(LOAN, "наследование имущества"));
        assertTrue(HearingListStrategy.matchesCategory("КАТЕГОРИЯ: О взыскании налогов и сборов", "налогов и сборов"));
        assertFalse(HearingListStrategy.matchesCategory("КАТЕГОРИЯ: О взыскании налогов АДМ. ИСТЕЦ: ФНС по сборам", "сборам"));
        assertFalse(HearingListStrategy.matchesCategory("Информация скрыта", "наследств"));
        Case tax = new Case();
        tax.setNames("КАТЕГОРИЯ: О взыскании налогов и сборов АДМ. ИСТЕЦ: ФНС");
        assertTrue(HearingListStrategy.matchesArticle(tax, new CASArticle("О взыскании налогов и сборов", ""), SoftStrictMode.SOFT_MODE));
        assertTrue(HearingListStrategy.matchesArticle(tax, new CivilArticle(), SoftStrictMode.SOFT_MODE), "no category asked");
    }

    @Test
    void leavesOtherRequestsToTheSearch() {
        SearchRequest request = SearchRequest.getInstance();
        assertFalse(HearingListStrategy.isApplicable(cc, request, "false"));
        request.setInstanceList(new Instance[]{Instance.FIRST, Instance.APPELLATION});
        assertFalse(HearingListStrategy.isApplicable(cc, request, null));
        request.setInstanceList(new Instance[]{Instance.FIRST});
        cc.setSearchPattern(SearchPattern.MOSGORSUD_PATTERN);
        assertFalse(HearingListStrategy.isApplicable(cc, request, null));
    }

    @Test
    void tellsEmptyDayFromErrorPage() {
        assertTrue(HearingListParser.isHearingList(Jsoup.parse("<div>На 13.09.2026 дел не назначено</div>")));
        assertTrue(HearingListParser.isHearingList(Jsoup.parse(HEAD)));
        assertFalse(HearingListParser.isHearingList(Jsoup.parse("<h1>504 Gateway Time-out</h1>")));
        assertFalse(HearingListParser.isHearingList(Jsoup.parse("")));
        assertFalse(HearingListParser.isHearingList(Jsoup.parse("найдете список дел, назначенных к слушанию на текущий день")));
    }

    @Test
    void learnsThatTheCaptchaIsGoneAndUsesTheSearch() {
        cc.setCaptchaCheckedOn(LocalDate.now().minusDays(30).toString());
        searchAnswer = "Данных по запросу не обнаружено";
        HearingListStrategy strategy = new HearingListStrategy(cc);
        strategy.run();
        assertFalse(cc.isHasCaptcha());
        assertEquals(LocalDate.now().toString(), cc.getCaptchaCheckedOn());
        assertEquals(Issue.NOT_FOUND_CASE, cc.getIssue());
        assertTrue(strategy.getResultCases().isEmpty(), "the lists, which do have cases, were not read");
    }

    @Test
    void asksOnceAndKeepsTheMarkWhileTheCaptchaIsThere() {
        cc.setCaptchaCheckedOn(null);
        new HearingListStrategy(cc).run();
        assertTrue(cc.isHasCaptcha());
        assertEquals(LocalDate.now().toString(), cc.getCaptchaCheckedOn());
        assertEquals(Issue.SUCCESS, cc.getIssue(), "read through the lists");
        assertEquals(1, searches.get());
        new HearingListStrategy(cc).run();
        assertEquals(1, searches.get(), "a fresh mark is trusted");
    }

    @Test
    void doesNotTakeAFormOrAnErrorPageForAnOpenSearch() {
        cc.setCaptchaCheckedOn(null);
        searchAnswer = "Номер дела Дата поступления Найти";
        new HearingListStrategy(cc).run();
        assertTrue(cc.isHasCaptcha());
        assertNull(cc.getCaptchaCheckedOn(), "nothing was learnt, so ask next time");
        assertEquals(Issue.SUCCESS, cc.getIssue());
    }

    @Test
    void marksAnOpenCourtThatStartedAskingForACaptcha() {
        cc.setHasCaptcha(false);
        cc.setCaptchaCheckedOn(null);
        cc.setStrategyName(StrategyName.PRIMARY_STRATEGY);
        new PrimaryStrategy(cc).run();
        assertEquals(Issue.CAPTCHA, cc.getIssue());
        assertTrue(cc.isHasCaptcha());
        ConfigurationHelper.analyzeIssues(List.of(cc));
        assertEquals(StrategyName.CAPTCHA_STRATEGY, cc.getStrategyName(), "the second lap reads it another way");
        new HearingListStrategy(cc).run();
        assertEquals(Issue.SUCCESS, cc.getIssue());
        assertEquals(1, searches.get());
    }

    @Test
    void doesNotAskForDaysThatHaveNotCome() {
        List<LocalDate> days = HearingListStrategy.days("30.09.2026", "31.12.2026", LocalDate.of(2026, 10, 2));
        assertEquals(List.of(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 2)), days);
    }
}
