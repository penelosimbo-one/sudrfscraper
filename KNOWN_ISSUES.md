# Known issues (checked 2026-12-22)

| Issue | State | Evidence |
|---|---|---|
| Courts moved from `court--region.sudrf.ru` to `court.region.sudrf.ru`; a hand-set `Host` header kept the old name and the request looped, so every court ended in "Server error" | Fixed, `ConnectorRedirectTest` | Art. 228, region 7, September 2026: 11 of 11 courts failed before; after the fix all 11 answer: 35 cases, 25 with texts, 5 minutes; the other 10 have no text link on the court page |
| The scraper had no overall request rate. The courts share one front server, which answers 429, then 302, then resets connections | Fixed, `CourtClientTest`: one pause for all threads, and a refusal (429 or a reset) stops everybody and is retried. A 302 is not recognised as a refusal: its target was not recorded | 305 requests to different courts in 8 minutes, the last 200 at one per second: no refusals. Default is one per 2 s (`dev.request.interval_ms`). The real limit is unknown, and runs longer than 8 minutes are untested. Moscow City Court document downloads (`Downloader`) are not paced |
| `hasCaptcha` in `config_sudrf.json` is out of date in both directions | Open | Of the 57 courts polled before the refusals: 3 marked open now ask for a captcha, 7 marked with a captcha no longer do |
| `src/main/resources/macOS/geckodriver` is a Linux binary, so Firefox never starts on a Mac from a source build. The page at `localhost:8080` still works in any browser | Open | `file src/main/resources/macOS/geckodriver` |
