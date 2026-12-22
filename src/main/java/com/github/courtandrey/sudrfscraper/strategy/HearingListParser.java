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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the page "cases listed for hearing on a date" and the fields the list does not have. */
class HearingListParser {
    private static final String LIST_TITLE = "Список дел, назначенных к слушанию на";
    private static final Pattern EMPTY_DAY = Pattern.compile("На \\d{2}\\.\\d{2}\\.\\d{4} дел не назначено");
    private static final Pattern DELO_ID = Pattern.compile("[?&]delo_id=(\\d+)");
    private static final Pattern NEW = Pattern.compile("[?&]new=(\\d*)");
    private static final int COLUMNS = 8;

    private final CourtConfiguration cc;
    private final String deloId;

    HearingListParser(CourtConfiguration cc, Field field) {
        this.cc = cc;
        this.deloId = firstInstanceDeloId(field);
    }

    /** The same section numbers the ordinary search uses (resources/searchpatterns). */
    private static String firstInstanceDeloId(Field field) {
        return switch (field) {
            case CRIMINAL -> "1540006";
            case CIVIL -> "1540005";
            case ADMIN -> "1500001";
            case CAS -> "41";
            case MATERIAL_PROCEEDING -> "1610001";
        };
    }

    /** A day without hearings has its own message, so an error page is never taken for an empty day. */
    static boolean isHearingList(Document page) {
        String text = page.text();
        return text.contains(LIST_TITLE) || EMPTY_DAY.matcher(text).find();
    }

    List<Case> parse(Document page) {
        List<Case> cases = new ArrayList<>();
        for (Element row : page.getElementsByTag("tr")) {
            Elements cells = row.children();
            if (cells.size() != COLUMNS) continue;
            Element card = cells.get(1).selectFirst("a[href*=case_id=]");
            if (card == null || !isFirstInstance(card.attr("href"))) continue;
            Case _case = new Case();
            _case.setRegion(cc.getRegion());
            _case.setName(cc.getName());
            _case.setCaseNumber(cells.get(1).text());
            _case.addLink(LinkType.META, absolute(card.attr("href")));
            _case.setNames(cells.get(4).text());
            _case.setJudge(cells.get(5).text());
            Element act = cells.get(7).selectFirst("a[href*=name_op=doc]");
            if (act != null) _case.addLink(LinkType.TEXT, absolute(act.attr("href")));
            cases.add(_case);
        }
        return cases;
    }

    private boolean isFirstInstance(String href) {
        Matcher id = DELO_ID.matcher(href);
        if (!id.find() || !id.group(1).equals(deloId)) return false;
        Matcher stage = NEW.matcher(href);
        return !stage.find() || stage.group(1).isEmpty() || stage.group(1).equals("0");
    }

    private String absolute(String href) {
        return href.startsWith("/") ? cc.getSearchString() + href : href;
    }

    /** Entry date, result date and result are only on the card. */
    static void fillFromCard(Case _case, Document card) {
        _case.setEntryDate(cardValue(card, "Дата поступления"));
        _case.setResultDate(cardValue(card, "Дата рассмотрения"));
        _case.setDecision(cardValue(card, "Результат рассмотрения"));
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
