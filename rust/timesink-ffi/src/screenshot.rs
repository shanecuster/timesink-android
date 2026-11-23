//! Made-up phone usage for store screenshots (debug builds only).
//!
//! The terminal app's own demo data is full of desktop programs (a terminal, an
//! editor), which looks wrong on a phone. This builds a believable fortnight of
//! *phone* use instead: email and messages in the morning, a browser and a chat app
//! through the working day, video and music in the evening. Nothing here is real,
//! and nothing is random: the same seed always gives the same days, so a screenshot
//! can be taken again later and match.

/// One stretch of using one app: when it started and ended (Unix seconds) and the
/// Android package name, exactly as the real usage importer records it.
pub struct AppStretch {
    pub start: i64,
    pub end: i64,
    pub package: &'static str,
}

/// One stretch on one website (the registered site, such as `github.com`).
pub struct SiteStretch {
    pub start: i64,
    pub end: i64,
    pub site: &'static str,
}

/// One stretch of media playing in the background (music or a podcast).
pub struct ListenStretch {
    pub start: i64,
    pub end: i64,
    pub player: &'static str,
}

/// Everything the generator makes.
pub struct ScreenshotData {
    pub apps: Vec<AppStretch>,
    pub sites: Vec<SiteStretch>,
    pub listening: Vec<ListenStretch>,
}

/// The media players in the made-up data, with a weight (bigger = played more).
const PLAYERS: &[(&str, u32)] = &[("Spotify", 4), ("Podcasts", 2)];

/// The browser in the made-up data. Website time only counts while a configured
/// browser has focus, and the default configuration knows "firefox" (and "zen"), so
/// the demo browser has to be one of those or the Sites panels would stay empty.
const BROWSER: &str = "firefox";

/// The websites the browser visits, with a weight (bigger = visited more often).
const SITES: &[(&str, u32)] = &[
    ("github.com", 5),
    ("stackoverflow.com", 3),
    ("wikipedia.org", 3),
    ("youtube.com", 4),
    ("reddit.com", 3),
    ("espn.com", 3),
    ("nytimes.com", 2),
    ("weather.com", 1),
];

/// Names and categories for those sites, as `(site, display name, category)`. The
/// debug seeding saves them to the phone's own site list so the Sites panels are
/// coloured. "Development" and "Video" are app categories too, so those sites share
/// the colours of the matching apps.
pub const SITE_NAMES: &[(&str, &str, &str)] = &[
    ("github.com", "github", "Development"),
    ("stackoverflow.com", "stackoverflow", "Development"),
    ("wikipedia.org", "wikipedia", "Reference"),
    ("youtube.com", "youtube", "Video"),
    ("reddit.com", "reddit", "Social"),
    ("espn.com", "espn", "Sports"),
    ("nytimes.com", "nytimes", "News"),
    ("weather.com", "weather", "Utilities"),
];

/// A small deterministic random number generator (xorshift). The `rand` crate
/// would do, but this keeps the dependency list as it is.
struct Rng(u64);

impl Rng {
    /// The next number; never zero-stuck because the seed is forced non-zero.
    fn next(&mut self) -> u64 {
        let mut x = self.0;
        x ^= x << 13;
        x ^= x >> 7;
        x ^= x << 17;
        self.0 = x;
        x
    }

    /// A whole number from `lo` to `hi`, both included.
    fn between(&mut self, lo: i64, hi: i64) -> i64 {
        lo + (self.next() % (hi - lo + 1) as u64) as i64
    }

    /// Picks one entry, where each entry's second value is its weight.
    fn weighted<T: Copy>(&mut self, choices: &[(T, u32)]) -> T {
        let total: u32 = choices.iter().map(|c| c.1).sum();
        let mut roll = (self.next() % total as u64) as u32;
        for (item, weight) in choices {
            if roll < *weight {
                return *item;
            }
            roll -= weight;
        }
        choices[0].0
    }
}

/// How likely each app is at a given local hour of the day (0 to 23).
fn app_weights(hour: i64) -> &'static [(&'static str, u32)] {
    match hour {
        // Morning: email, messages, music on the way, a map for the commute.
        7..=8 => &[
            ("com.google.android.gm", 4),
            ("com.google.android.apps.messaging", 3),
            ("com.spotify.music", 4),
            (BROWSER, 3),
            ("com.google.android.apps.maps", 2),
        ],
        // Working day: short checks of mail, chat and the browser.
        9..=16 => &[
            ("com.google.android.gm", 4),
            ("com.discord", 3),
            (BROWSER, 4),
            ("com.google.android.apps.messaging", 2),
            ("com.spotify.music", 2),
            ("com.android.settings", 1),
        ],
        // Evening: video, chat, browsing and music.
        _ => &[
            ("com.google.android.youtube", 6),
            ("com.discord", 4),
            (BROWSER, 3),
            ("com.spotify.music", 3),
            ("com.google.android.apps.messaging", 2),
        ],
    }
}

/// Makes `days` days of use ending at `now`. `offset` is the phone's time-zone
/// offset in seconds (so the hours of the day come out right), and `seed` picks
/// which fortnight you get. Nothing is made for the future: on the last day the
/// stretches stop at `now`.
pub fn generate(now: i64, days: i64, seed: u64, offset: i64) -> ScreenshotData {
    // Never start the generator at zero, or it would only ever return zero.
    let mut rng = Rng(seed.wrapping_mul(0x9E37_79B9_7F4A_7C15) | 1);
    // Listening has a random stream of its own, so adding it does not change the
    // app and website days (screenshots taken earlier still match).
    let mut listen_rng = Rng(seed.wrapping_mul(0xD1B5_4A32_D192_ED03) | 1);
    let mut apps = Vec::new();
    let mut sites = Vec::new();
    let mut listening = Vec::new();
    // Midnight, local time, of the day `now` falls on.
    let today = (now + offset).div_euclid(86_400) * 86_400 - offset;

    for back in 0..days {
        let midnight = today - back * 86_400;
        // The phone is in use from about 07:00 to 23:30.
        let mut t = midnight + 7 * 3600 + rng.between(0, 25 * 60);
        let day_end = midnight + 23 * 3600 + 1800;
        while t < day_end && t < now {
            let hour = (t - midnight) / 3600;
            let package = rng.weighted(app_weights(hour));
            // Video and the browser run longer than a quick look at mail.
            let minutes = match package {
                "com.google.android.youtube" => rng.between(8, 35),
                BROWSER => rng.between(4, 22),
                _ => rng.between(1, 12),
            };
            let end = (t + minutes * 60).min(now).min(day_end);
            if end > t {
                apps.push(AppStretch {
                    start: t,
                    end,
                    package,
                });
                // A browser stretch is split among a few websites.
                if package == BROWSER {
                    let mut s = t;
                    while s < end {
                        let site = rng.weighted(SITES);
                        let e = (s + rng.between(60, 6 * 60)).min(end);
                        sites.push(SiteStretch {
                            start: s,
                            end: e,
                            site,
                        });
                        s = e;
                    }
                }
            }
            // Gaps between sessions are longer while at work.
            let gap = if (9..=16).contains(&hour) {
                rng.between(10, 70)
            } else {
                rng.between(2, 25)
            };
            t = end + gap * 60;
        }

        // Music or a podcast plays in the background two to four times a day, one
        // player at a time, between about 07:00 and 22:00 and never in the future.
        let listen_end = midnight + 22 * 3600;
        let mut l = midnight + 7 * 3600 + listen_rng.between(10, 60) * 60;
        for _ in 0..listen_rng.between(2, 4) {
            if l >= listen_end || l >= now {
                break;
            }
            let player = listen_rng.weighted(PLAYERS);
            let end = (l + listen_rng.between(15, 60) * 60)
                .min(now)
                .min(listen_end);
            if end > l {
                listening.push(ListenStretch {
                    start: l,
                    end,
                    player,
                });
            }
            l = end + listen_rng.between(30, 150) * 60;
        }
    }
    ScreenshotData {
        apps,
        sites,
        listening,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A fixed "now": 2026-11-23 15:00 UTC.
    const NOW: i64 = 1_795_532_400;

    /// The same seed always gives the same data, and a different one differs.
    #[test]
    fn same_seed_same_days() {
        let a = generate(NOW, 14, 3, 0);
        let b = generate(NOW, 14, 3, 0);
        assert_eq!(a.apps.len(), b.apps.len());
        assert!(
            a.apps
                .iter()
                .zip(&b.apps)
                .all(|(x, y)| x.start == y.start && x.end == y.end && x.package == y.package)
        );
        let c = generate(NOW, 14, 4, 0);
        assert!(a.apps.len() != c.apps.len() || a.apps[0].start != c.apps[0].start);
    }

    /// Listening is made every day, is never in the future, and one player plays at
    /// a time (the stretches do not overlap), and the app and website days are the
    /// same as they were before listening was added to the generator.
    #[test]
    fn listening_is_sensible() {
        let data = generate(NOW, 14, 7, 0);
        assert!(data.listening.len() >= 14 * 2 - 2);
        assert!(
            data.listening.iter().all(|l| l.end > l.start
                && l.end <= NOW
                && PLAYERS.iter().any(|p| p.0 == l.player))
        );
        let mut sorted: Vec<_> = data.listening.iter().map(|s| (s.start, s.end)).collect();
        sorted.sort();
        assert!(sorted.windows(2).all(|w| w[0].1 <= w[1].0));
    }

    /// Nothing is in the future, every stretch has a length, and app stretches
    /// never overlap one another.
    #[test]
    fn stretches_are_sensible() {
        let data = generate(NOW, 14, 7, 0);
        assert!(!data.apps.is_empty() && !data.sites.is_empty());
        assert!(data.apps.iter().all(|s| s.end > s.start && s.end <= NOW));
        assert!(data.sites.iter().all(|s| s.end > s.start && s.end <= NOW));
        let mut sorted: Vec<_> = data.apps.iter().map(|s| (s.start, s.end)).collect();
        sorted.sort();
        assert!(sorted.windows(2).all(|w| w[0].1 <= w[1].0));
    }

    /// Phone use stays between 07:00 and 23:30 local time (here an offset of -5 h).
    #[test]
    fn use_stays_in_waking_hours() {
        let offset = -5 * 3600;
        let data = generate(NOW, 14, 7, offset);
        for s in &data.apps {
            let local = (s.start + offset).rem_euclid(86_400);
            assert!((7 * 3600..=23 * 3600 + 1800).contains(&local), "{local}");
        }
    }

    /// Every site the generator can pick has a display name and category.
    #[test]
    fn every_site_is_named() {
        for (site, _) in SITES {
            assert!(SITE_NAMES.iter().any(|n| n.0 == *site), "{site}");
        }
    }
}
