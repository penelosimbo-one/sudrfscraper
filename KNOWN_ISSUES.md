# Known issues (checked 2026-12-22)

| Issue | State | Evidence |
|---|---|---|
| Courts moved from `court--region.sudrf.ru` to `court.region.sudrf.ru`; a hand-set `Host` header kept the old name and the request looped, so every court ended in "Server error" | Fixed, `ConnectorRedirectTest` | Art. 228, region 7, September 2026: 11 of 11 courts failed before; after the fix the first courts return cases with texts. The full region has not been run to the end |
| The scraper has no overall request rate. The courts share one front server, which answers 429, then 302, then resets connections | Open | One court per region (84 courts) was polled 8 at a time while the scraper ran; the 429 came first, and every answer from region 61 on is unusable |
| `hasCaptcha` in `config_sudrf.json` is out of date in both directions | Open | Of the 57 courts polled before the refusals: 3 marked open now ask for a captcha, 7 marked with a captcha no longer do |
| `src/main/resources/macOS/geckodriver` is a Linux binary, so Firefox never starts on a Mac from a source build. The page at `localhost:8080` still works in any browser | Open | `file src/main/resources/macOS/geckodriver` |
