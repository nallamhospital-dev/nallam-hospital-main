package com.nallam.hms.masters.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds our item for a line of a supplier's bill (K09 §3). It answers only when exactly one item
 * fits: a wrong guess would put stock on the wrong medicine, so anything less certain comes back as
 * suggestions for a person to choose from.
 */
public final class ItemMatcher {

  public enum How {
    REMEMBERED,
    CODE,
    NAME
  }

  public record Known(
      long id, String code, String barcode, String brand, String strength, String form) {}

  public record Match(How how, Long itemId, List<Long> suggestions) {}

  static final int MAX_SUGGESTIONS = 3;

  private static final Pattern PACK =
      Pattern.compile("\\b\\d+\\s*x\\s*\\d+\\b|\\b\\d+\\s?'s\\b|\\b\\d+s\\b");
  private static final Pattern TOKEN = Pattern.compile("\\d+(?:\\.\\d+)?|[a-z]+|%");

  private static final Map<String, String> FORMS = new HashMap<>();

  static {
    form("tablet", "tab", "tabs", "tablet", "tablets");
    form("capsule", "cap", "caps", "capsule", "capsules");
    form("syrup", "syp", "syr", "syrup");
    form("injection", "inj", "injection");
    form("cream", "cream");
    form("ointment", "oint", "ointment");
    form("drops", "drop", "drops");
    form("powder", "powder");
    form("inhaler", "inhaler");
  }

  private static void form(String name, String... words) {
    for (String w : words) {
      FORMS.put(w, name);
    }
  }

  /** The words and numbers that tell one medicine from another, and its form when it is stated. */
  record Key(Set<String> tokens, String form, String root) {}

  private record Entry(Known item, Key key) {}

  private final List<Entry> entries;
  private final Map<String, Long> remembered;
  private final Map<String, Set<Long>> byCode = new HashMap<>();
  private final Map<String, Set<Long>> byName = new HashMap<>();

  public ItemMatcher(Collection<Known> items, Map<String, Long> remembered) {
    this.remembered = remembered;
    this.entries = new ArrayList<>(items.size());
    for (Known i : items) {
      String full = i.strength() == null ? i.brand() : i.brand() + " " + i.strength();
      Key k = key(full);
      entries.add(new Entry(i, k.form() == null ? new Key(k.tokens(), form(i), k.root()) : k));
      index(byCode, i.code(), i.id());
      index(byCode, i.barcode(), i.id());
      index(byName, nameKey(i.brand()), i.id());
      index(byName, nameKey(full), i.id());
      index(byName, nameKey(ItemName.of(i.brand(), i.strength())), i.id());
    }
  }

  /** The key a supplier's name is remembered by: lower case, single spaces, no punctuation. */
  public static String nameKey(String name) {
    return name == null
        ? ""
        : name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}.%/+]+", " ").strip();
  }

  public Match match(String name, String code) {
    Long kept = remembered.get(nameKey(name));
    if (kept != null && entries.stream().anyMatch(e -> e.item().id() == kept)) {
      return new Match(How.REMEMBERED, kept, List.of());
    }
    Long alone = only(byCode.get(plain(name)));
    if (alone != null) {
      return new Match(How.CODE, alone, List.of());
    }
    Key wanted = key(name);
    Long named = byName(name, wanted);
    // Suppliers print their own codes, and one can equal the code of another item of ours: a code
    // says something only when the name is of the same brand.
    Long coded = only(byCode.get(plain(code)));
    if (coded != null && !coded.equals(named) && !sameBrand(wanted, coded)) {
      coded = null;
    }
    if (coded == null) {
      return named == null
          ? new Match(null, null, suggestions(wanted))
          : new Match(How.NAME, named, List.of());
    }
    if (coded.equals(named) || named == null && codeFits(wanted, coded)) {
      return new Match(How.CODE, coded, List.of());
    }
    return new Match(
        null,
        null,
        Stream.of(Stream.of(coded), Stream.ofNullable(named), suggestions(wanted).stream())
            .flatMap(Function.identity())
            .distinct()
            .limit(MAX_SUGGESTIONS)
            .toList());
  }

  private Long byName(String name, Key wanted) {
    Set<Long> ids = byName.getOrDefault(nameKey(name), Set.of());
    if (!ids.isEmpty()) {
      return only(ids);
    }
    List<Entry> same =
        entries.stream()
            .filter(e -> !wanted.tokens().isEmpty() && e.key().tokens().equals(wanted.tokens()))
            .filter(e -> formsAgree(wanted, e.key()))
            .toList();
    return same.size() == 1 ? same.getFirst().item().id() : null;
  }

  /** The same words, and no strength that the item does not have; "Dolo" fits Dolo 650. */
  private boolean codeFits(Key wanted, long id) {
    return entries.stream()
        .filter(e -> e.item().id() == id)
        .map(Entry::key)
        .anyMatch(
            k ->
                wanted.root() != null
                    && words(wanted).equals(words(k))
                    && formsAgree(wanted, k)
                    && k.tokens().containsAll(wanted.tokens()));
  }

  private boolean sameBrand(Key wanted, long id) {
    return wanted.root() != null
        && entries.stream()
            .anyMatch(e -> e.item().id() == id && sameRoot(wanted.root(), e.key().root()));
  }

  private static Set<String> words(Key k) {
    return k.tokens().stream()
        .filter(t -> !Character.isDigit(t.charAt(0)))
        .collect(Collectors.toSet());
  }

  private List<Long> suggestions(Key wanted) {
    if (wanted.root() == null) {
      return List.of();
    }
    return entries.stream()
        .filter(e -> sameRoot(wanted.root(), e.key().root()))
        .sorted(
            Comparator.comparingDouble((Entry e) -> -likeness(wanted, e.key()))
                .thenComparing(e -> e.item().brand()))
        .limit(MAX_SUGGESTIONS)
        .map(e -> e.item().id())
        .toList();
  }

  static Key key(String text) {
    String s = text == null ? "" : text.toLowerCase(Locale.ROOT);
    s = PACK.matcher(s).replaceAll(" ");
    Set<String> tokens = new TreeSet<>();
    String form = null;
    String root = null;
    Matcher m = TOKEN.matcher(s);
    while (m.find()) {
      String t = m.group();
      if (FORMS.containsKey(t)) {
        form = FORMS.get(t);
      } else if (!"mg".equals(t)) {
        // mg is what a bare number on a strip means; mcg, g and ml stay, so they never match it.
        tokens.add(t);
        if (root == null && Character.isLetter(t.charAt(0))) {
          root = t;
        }
      }
    }
    return new Key(tokens, form, root);
  }

  private static String form(Known i) {
    return i.form() == null ? null : FORMS.get(i.form().toLowerCase(Locale.ROOT));
  }

  private static boolean formsAgree(Key a, Key b) {
    return a.form() == null || b.form() == null || a.form().equals(b.form());
  }

  private static double likeness(Key a, Key b) {
    Set<String> all = new HashSet<>(a.tokens());
    all.addAll(b.tokens());
    Set<String> both = new HashSet<>(a.tokens());
    both.retainAll(b.tokens());
    return (double) both.size() / all.size() + (formsAgree(a, b) ? 0.1 : 0);
  }

  private static boolean sameRoot(String a, String b) {
    return b != null && (a.equals(b) || Math.min(a.length(), b.length()) >= 5 && oneEdit(a, b));
  }

  /** One letter typed wrong, missing or extra. */
  private static boolean oneEdit(String a, String b) {
    if (Math.abs(a.length() - b.length()) > 1) {
      return false;
    }
    int i = 0;
    while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) {
      i++;
    }
    String restA = a.substring(i);
    String restB = b.substring(i);
    return a.length() == b.length()
        ? restA.isEmpty() || restA.substring(1).equals(restB.substring(1))
        : a.length() > b.length()
            ? restA.substring(1).equals(restB)
            : restB.substring(1).equals(restA);
  }

  private static void index(Map<String, Set<Long>> map, String key, long id) {
    String k = plain(key);
    if (!k.isEmpty()) {
      map.computeIfAbsent(k, x -> new HashSet<>()).add(id);
    }
  }

  private static String plain(String s) {
    return s == null ? "" : s.strip().toLowerCase(Locale.ROOT);
  }

  private static Long only(Set<Long> ids) {
    return ids != null && ids.size() == 1 ? ids.iterator().next() : null;
  }
}
