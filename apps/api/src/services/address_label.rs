//! Shared helper for cleaning verbose Nominatim / highway location labels
//! into concise, human-readable place names.

/// Clean a raw geocoded address or road label into a readable place name.
///
/// Examples:
/// - `"2, Stevens Pass Highway, King County, Washington, 98288, United States"` -> `"Stevens Pass"`
/// - `"US Stevens Pass US 2 Highway"` -> `"Stevens Pass"`
/// - `"ChargePoint, Northeast 8th Street, Bellevue, King County, Washington, 98004, United States"` -> `"ChargePoint, Bellevue"`
/// - `"Home"` -> `"Home"`
pub fn clean_location_label(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return String::new();
    }

    if !trimmed.contains(',') {
        let cleaned = strip_highway_noise(trimmed);
        return if cleaned.is_empty() {
            trimmed.to_owned()
        } else {
            cleaned
        };
    }

    let mut parts: Vec<&str> = trimmed
        .split(',')
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .collect();

    // Strip trailing country names
    while parts.len() > 1 && is_country_suffix(parts[parts.len() - 1]) {
        parts.pop();
    }
    // Strip trailing postal codes
    while parts.len() > 1 && is_postal_code(parts[parts.len() - 1]) {
        parts.pop();
    }
    // Strip trailing "WA 98288" style state + zip
    if parts.len() > 1 && is_state_with_postal(parts[parts.len() - 1]) {
        let state_token = parts[parts.len() - 1]
            .split_whitespace()
            .next()
            .unwrap_or("");
        parts.pop();
        if parts.len() == 1 && is_two_letter_region(state_token) {
            let lead = strip_leading_number(parts[0]);
            let lead_clean = strip_highway_noise(lead);
            return if lead_clean.is_empty() {
                format!("{}, {state_token}", parts[0])
            } else {
                format!("{lead_clean}, {state_token}")
            };
        }
    }
    // Strip trailing full state names when preceded by county or highway
    if parts.len() >= 3 && parts[parts.len() - 2].ends_with(" County") {
        parts.pop(); // remove state
    }
    // Strip trailing standalone 2-letter state when we have street/POI + city
    if parts.len() >= 3 && is_two_letter_region(parts[parts.len() - 1]) {
        parts.pop();
    }
    // Strip county segments anywhere at the tail (e.g. "King County")
    while parts.len() >= 2 && parts[parts.len() - 1].ends_with(" County") {
        parts.pop();
    }
    // Drop leading bare route / house number segments (e.g. "2" in "2, Stevens Pass Highway")
    while parts.len() >= 2 && is_bare_number(parts[0]) {
        parts.remove(0);
    }

    if parts.is_empty() {
        return trimmed.to_owned();
    }

    if parts.len() == 1 {
        let cleaned = strip_highway_noise(strip_leading_number(parts[0]));
        return if cleaned.is_empty() {
            parts[0].to_owned()
        } else {
            cleaned
        };
    }

    let first_raw = strip_leading_number(parts[0]);
    let first = strip_highway_noise(first_raw);
    let first_final = if first.is_empty() {
        first_raw
    } else {
        first.as_str()
    };
    let last_raw = parts[parts.len() - 1];
    let last = strip_highway_noise(last_raw);
    let last_final = if last.is_empty() {
        last_raw
    } else {
        last.as_str()
    };

    if first_final.eq_ignore_ascii_case(last_final) {
        first_final.to_owned()
    } else {
        format!("{first_final}, {last_final}")
    }
}

fn is_country_suffix(s: &str) -> bool {
    matches!(
        s.to_ascii_lowercase().as_str(),
        "usa"
            | "u.s.a."
            | "us"
            | "u.s."
            | "united states"
            | "united states of america"
            | "canada"
            | "mexico"
            | "united kingdom"
            | "uk"
    )
}

fn is_bare_number(s: &str) -> bool {
    !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit() || b == b'-')
}

fn is_postal_code(s: &str) -> bool {
    let bytes = s.as_bytes();
    if bytes.len() == 5 && bytes.iter().all(|b| b.is_ascii_digit()) {
        return true;
    }
    if bytes.len() == 10
        && bytes[5] == b'-'
        && bytes[..5].iter().all(|b| b.is_ascii_digit())
        && bytes[6..].iter().all(|b| b.is_ascii_digit())
    {
        return true;
    }
    false
}

fn is_two_letter_region(s: &str) -> bool {
    s.len() == 2 && s.bytes().all(|b| b.is_ascii_uppercase())
}

fn is_state_with_postal(s: &str) -> bool {
    let mut iter = s.split_whitespace();
    let Some(first) = iter.next() else {
        return false;
    };
    let Some(last) = iter.last() else {
        return false;
    };
    first.bytes().all(|b| b.is_ascii_alphabetic()) && is_postal_code(last)
}

fn strip_leading_number(s: &str) -> &str {
    let trimmed = s.trim();
    if let Some((first, rest)) = trimmed.split_once(' ') {
        let is_num = first.bytes().next().is_some_and(|b| b.is_ascii_digit())
            && first
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'-');
        if is_num && !rest.trim().is_empty() {
            return rest.trim();
        }
    }
    trimmed
}

/// Strip highway/route noise like `US 2`, `US `, `State Route 2`, `SR 2`, `Highway`, `Hwy`
/// when paired with a meaningful landmark/place name.
fn strip_highway_noise(s: &str) -> String {
    let tokens: Vec<&str> = s.split_whitespace().collect();
    if tokens.is_empty() {
        return String::new();
    }

    let mut kept: Vec<&str> = Vec::with_capacity(tokens.len());
    let mut i = 0;
    while i < tokens.len() {
        let lower = tokens[i].to_ascii_lowercase();
        let next_is_route_num = tokens.get(i + 1).is_some_and(|n| {
            n.bytes().any(|b| b.is_ascii_digit())
                && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
        });

        // Skip "US 2", "U.S. 2", "SR 2", "WA 522"
        if matches!(lower.as_str(), "us" | "u.s." | "sr" | "wa") && next_is_route_num {
            i += 2;
            continue;
        }
        // Skip "State Route 2"
        if lower == "state"
            && tokens
                .get(i + 1)
                .is_some_and(|n| n.eq_ignore_ascii_case("route"))
        {
            i += if tokens
                .get(i + 2)
                .is_some_and(|n| n.bytes().all(|b| b.is_ascii_digit()))
            {
                3
            } else {
                2
            };
            continue;
        }
        // Skip bare leading "US" / "U.S." prefix when more words remain
        if matches!(lower.as_str(), "us" | "u.s.") && tokens.len() > 1 {
            i += 1;
            continue;
        }
        // Skip trailing/standalone "Highway" / "Hwy" if other landmark words remain
        if matches!(lower.as_str(), "highway" | "hwy" | "hwy.") {
            i += 1;
            continue;
        }

        kept.push(tokens[i]);
        i += 1;
    }

    let cleaned = kept.join(" ");
    if cleaned.is_empty() {
        s.trim().to_owned()
    } else {
        cleaned
    }
}

#[cfg(test)]
mod tests {
    use super::clean_location_label;

    #[test]
    fn cleans_stevens_pass_variants() {
        assert_eq!(
            clean_location_label("US Stevens Pass US 2 Highway"),
            "Stevens Pass"
        );
        assert_eq!(
            clean_location_label(
                "2, Stevens Pass Highway, King County, Washington, 98288, United States"
            ),
            "Stevens Pass"
        );
    }

    #[test]
    fn cleans_poi_with_city_and_county() {
        assert_eq!(
            clean_location_label(
                "ChargePoint, Northeast 8th Street, Bellevue, King County, Washington, 98004, United States"
            ),
            "ChargePoint, Bellevue"
        );
    }

    #[test]
    fn preserves_saved_place_names() {
        assert_eq!(clean_location_label("Home"), "Home");
        assert_eq!(clean_location_label("Work"), "Work");
    }

    #[test]
    fn falls_back_when_only_route_number() {
        assert_eq!(
            clean_location_label("US 2, Chelan County, Washington, United States"),
            "US 2"
        );
    }
}
