package com.github.courtandrey.sudrfscraper.strategy;

import com.github.courtandrey.sudrfscraper.configuration.courtconfiguration.CourtConfiguration;
import com.github.courtandrey.sudrfscraper.service.CourtClient;
import com.github.courtandrey.sudrfscraper.service.SeleniumHelper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.io.IOException;

public class Connector {
    protected CourtConfiguration courtConfiguration;
    private final RequestBuilder builder;

    public Connector(CourtConfiguration courtConfiguration) {
        this.courtConfiguration = courtConfiguration;
        builder = new RequestBuilder(courtConfiguration.getLevel());
    }

    public Document getDocument(String url) throws IOException {
        switch (courtConfiguration.getConnection()) {
            case SELENIUM -> {
                return getSeleniumText(url);
            }
            case REQUEST -> {
                return getRequestText(url);
            }
            default -> throw new UnsupportedOperationException("Unknown Connection Type");
        }
    }

    Document getRequestText(String url) throws IOException {
        return Jsoup.parse(CourtClient.getInstance().getPage(builder.get(url), 30*1000));
    }

    Document getSeleniumText(String href) {
        return Jsoup.parse(SeleniumHelper.getInstance().getPage(href,10));
    }
}
