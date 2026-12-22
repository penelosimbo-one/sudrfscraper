package com.github.courtandrey.sudrfscraper.configuration.courtconfiguration;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.github.courtandrey.sudrfscraper.configuration.searchrequest.Field;
import com.github.courtandrey.sudrfscraper.service.logger.LoggingLevel;
import com.github.courtandrey.sudrfscraper.service.logger.Message;
import com.github.courtandrey.sudrfscraper.service.logger.SimpleLogger;
import com.github.courtandrey.sudrfscraper.strategy.Connection;
import lombok.Data;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Objects;

@JsonAutoDetect
@Data
public class CourtConfiguration {
    private int id;
    private int region;
    private String searchString;
    private StrategyName strategyName;
    private Level level;
    private Issue issue;
    private HashMap<Field,String> workingUrl;
    private SearchPattern searchPattern;
    private String vnkod;
    private String name;
    private Connection connection;
    private boolean hasCaptcha;
    /** ISO date on which the court's own answer last confirmed {@link #hasCaptcha}; null if it never did. */
    private String captchaCheckedOn;

    /** Courts turn the captcha on and off, so a mark is a hint with an age, not a fact. */
    private static final int CAPTCHA_RECHECK_DAYS = 30;

    /** Records what the court has just answered. */
    public void markCaptcha(boolean asked, LocalDate today) {
        if (hasCaptcha != asked) {
            SimpleLogger.log(LoggingLevel.INFO, "Captcha mark changed: " + name + (asked ? " asks for it now" : " no longer asks for it"));
        }
        hasCaptcha = asked;
        captchaCheckedOn = today.toString();
    }

    /** Whether a court marked with a captcha should be asked again if it still has one. */
    public boolean needsCaptchaCheck(LocalDate today) {
        return hasCaptcha && (captchaCheckedOn == null
                || !LocalDate.parse(captchaCheckedOn).plusDays(CAPTCHA_RECHECK_DAYS).isAfter(today));
    }

    @JsonIgnore
    public void putWorkingUrl(Field field, String value) {
        workingUrl.put(field,value);
    }

    @JsonIgnore
    public boolean isSingleStrategy() {
        return connection == Connection.SELENIUM || strategyName == StrategyName.CAPTCHA_STRATEGY;
    }

    @Override
    public String toString() {
        return String.format(Message.COURT_CONFIG_TO_STRING.toString(),name,searchString);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CourtConfiguration that = (CourtConfiguration) o;
        return Objects.equals(searchString, that.searchString);
    }

    @Override
    public int hashCode() {
        return Objects.hash(searchString);
    }

}
