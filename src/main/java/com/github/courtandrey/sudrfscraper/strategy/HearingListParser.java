package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Field;
import com.github.courtandrey.sudrfscraper.dump.model.Case;
import com.github.courtandrey.sudrfscraper.dump.model.LinkType;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the page "cases listed for hearing on a date" and the fields the list does not have. */
class HearingListParser {
    // With a date: courts without the module offer "список дел, назначенных к слушанию на текущий день".
    private static final Pattern LIST_TITLE =
            Pattern.compile("Список дел(?: и материалов)?, назначенных к слушанию на \\d{2}\\.\\d{2}\\.\\d{4}");
    private static final Pattern EMPTY_DAY = Pattern.compile("На \\d{2}\\.\\d{2}\\.\\d{4} дел не назначено");
    // The two layouts name the same parameters "delo_id" and "_deloId", "new" and "_new".
    private static final Pattern DELO_ID = Pattern.compile("[?&](?:delo_id|_deloId)=(\\d+)");
    private static final Pattern NEW = Pattern.compile("[?&]_?new=(\\d*)");
    // Only in the second layout: civil appeals differ from the first instance by this alone.
    private static final Pattern CASE_TYPE = Pattern.compile("[?&]_caseType=(\\d*)");
    private static final Pattern SERVER = Pattern.compile("[?&]srv_num=(\\d+)");
    private static final String CIVIL = "1540005";
    private static final Pattern CAS_CATEGORY = Pattern.compile("^\\s*Категория: 3\\.\\d+ - ");
    private static final int COLUMNS = 8;
    /** The second layout (VNKOD_PATTERN) has one more column, "Событие", after the time. */
    private static final int COLUMNS_WITH_EVENT = 9;

    // The first label is the usual one, the others are used by the courts of Ulyanovsk region:
    // civil and CAS, criminal, administrative cases.
    private static final List<String> RESULT_DATE = List.of("Дата рассмотрения",
            "Дело рассмотрено (выдан приказ)", "Дата рассмотрения дела",
            "Дата вынесения постановления (определения) по делу");
    private static final List<String> RESULT = List.of("Результат рассмотрения", "Результат рассмотрения по делу",
            "Результат рассмотрения (подготовки к рассмотрению) дела");

    private final CourtConfiguration cc;
    private final Field field;
    private final String deloId;

    HearingListParser(CourtConfiguration cc, Field field) {
        this.cc = cc;
        this.field = field;
        this.deloId = firstInstanceDeloId(field);
    }

    /** The same section numbers the ordinary search uses (resources/searchpatterns). */
    private static String firstInstanceDeloId(Field field) {
        return switch (field) {
            case CRIMINAL -> "1540006";
            case CIVIL -> CIVIL;
            case ADMIN -> "1500001";
            case CAS -> "41";
            case MATERIAL_PROCEEDING -> "1610001";
        };
    }

    /** A court of several buildings keeps the cases of each on its own server and shows one at a time. */
    static boolean hasOtherServers(Document page) {
        return page.selectFirst(".other_link_serv a") != null;
    }

    /** Reads the page where the court asks to choose a server. */
    static SortedSet<Integer> servers(Document chooser) {
        SortedSet<Integer> servers = new TreeSet<>();
        for (Element link : chooser.select("ul.statUl a[href*=srv_num=]")) {
            Matcher number = SERVER.matcher(link.attr("href"));
            if (number.find()) servers.add(Integer.parseInt(number.group(1)));
        }
        return servers;
    }

    /** A day without hearings has its own message, so an error page is never taken for an empty day. */
    static boolean isHearingList(Document page) {
        String text = page.text();
        return LIST_TITLE.matcher(text).find() || EMPTY_DAY.matcher(text).find();
    }

    List<Case> parse(Document page) {
        List<Case> cases = new ArrayList<>();
        for (Element row : page.getElementsByTag("tr")) {
            Elements cells = row.children();
            if (cells.size() != COLUMNS && cells.size() != COLUMNS_WITH_EVENT) continue;
            int shift = cells.size() - COLUMNS;
            Element card = cells.get(1).selectFirst("a[href*=name_op=case]");
            if (card == null || !isFirstInstance(card.attr("href"), cells.get(4 + shift).text())) continue;
            Case _case = new Case();
            _case.setRegion(cc.getRegion());
            _case.setName(cc.getName());
            _case.setCaseNumber(cells.get(1).text());
            _case.addLink(LinkType.META, absolute(card.attr("href")));
            _case.setNames(cells.get(4 + shift).text());
            _case.setJudge(cells.get(5 + shift).text());
            Element act = cells.get(7 + shift).selectFirst("a[href*=name_op=doc], a[href*=_doc=1]");
            if (act != null) _case.addLink(LinkType.TEXT, absolute(act.attr("href")));
            cases.add(_case);
        }
        return cases;
    }

    private boolean isFirstInstance(String href, String info) {
        Matcher id = DELO_ID.matcher(href);
        if (!id.find()) return false;
        // Ulyanovsk courts keep CAS cases among the civil ones and tell them by the category number.
        boolean casAmongCivil = id.group(1).equals(CIVIL) && CAS_CATEGORY.matcher(info).find();
        if (casAmongCivil ? field != Field.CAS : !id.group(1).equals(deloId)) return false;
        return isZeroOrAbsent(NEW, href) && isZeroOrAbsent(CASE_TYPE, href);
    }

    private static boolean isZeroOrAbsent(Pattern parameter, String href) {
        Matcher value = parameter.matcher(href);
        return !value.find() || value.group(1).isEmpty() || value.group(1).equals("0");
    }

    private String absolute(String href) {
        return href.startsWith("/") ? cc.getSearchString() + href : href;
    }

    /** Entry date, result date and result are only on the card. */
    static void fillFromCard(Case _case, Document card) {
        _case.setEntryDate(cardValue(card, List.of("Дата поступления")));
        _case.setResultDate(cardValue(card, RESULT_DATE));
        _case.setDecision(cardValue(card, RESULT));
    }

    /** The labels are tried in order: a card can hold several of them. */
    private static String cardValue(Document card, List<String> labels) {
        for (String label : labels) {
            String value = cardValue(card, label);
            if (value != null) return value;
        }
        return null;
    }

    private static String cardValue(Document card, String label) {
        for (Element row : card.getElementsByTag("tr")) {
            Elements cells = row.children();
            if (cells.size() == 2 && cells.get(0).text().trim().equalsIgnoreCase(label)) {
                String value = cells.get(1).text().trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }
}
