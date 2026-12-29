package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Text;

/**
 * Decides what each link and image of a page becomes in the published site (Independent Review 007,
 * F-023). It runs before rendering and rewrites the document in place:
 *
 * <ul>
 *   <li>a link to a page becomes a relative link to that page's address, with its anchor checked;
 *   <li>a link to a tracked file that is not a page is shown as its repository path, and the file is
 *       never read or copied; this includes excluded files such as hints, which are shown by name only;
 *   <li>an image is copied only if policy allows it: a tracked, regular, image-type file inside the
 *       publication roots, not excluded, not through a symbolic link, and at most 2 MiB;
 *   <li>a remote resource (a web or protocol-relative address) is never loaded;
 *   <li>any other address scheme (such as {@code javascript:} or {@code data:}) is dropped;
 *   <li>a target outside the repository, or through a symbolic link, is dropped.
 * </ul>
 *
 * <p>A dropped link keeps its text, so the page still reads correctly, and each drop is a violation.
 */
final class LinkResolver {

  /** The largest image that is copied to the site. */
  static final long MAX_IMAGE_BYTES = 2L * 1024 * 1024;

  private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*:");

  private final Path repoRoot;
  private final Path realRoot;
  private final TrackedFiles tracked;
  private final PublicationPolicy policy;
  private final Set<String> pages;
  private final Map<String, Set<String>> anchors;

  /**
   * @param pages the repository paths of the pages that are published
   * @param anchors for each page, the heading ids it has
   */
  LinkResolver(Path repoRoot, TrackedFiles tracked, PublicationPolicy policy, Set<String> pages, Map<String, Set<String>> anchors) throws IOException {
    this.repoRoot = repoRoot;
    this.realRoot = repoRoot.toRealPath();
    this.tracked = tracked;
    this.policy = policy;
    this.pages = pages;
    this.anchors = anchors;
  }

  /** Whether an address leads to a web resource: a web link, or an image that would load one. */
  static boolean isWebExternal(String destination) {
    String lower = destination.toLowerCase(Locale.ROOT);
    return lower.startsWith("http://") || lower.startsWith("https://") || destination.startsWith("//");
  }

  /** Rewrites every link and image of {@code document}, the page at {@code page}, and records the images to copy. */
  void resolve(String page, Node document, List<Violation> out, Set<String> images) throws IOException {
    List<Node> found = new ArrayList<>();
    document.accept(new AbstractVisitor() {
      @Override
      public void visit(Link link) {
        found.add(link);
        visitChildren(link);
      }

      @Override
      public void visit(Image image) {
        found.add(image);
        visitChildren(image);
      }
    });
    for (Node node : found) {
      if (node instanceof Image image) {
        resolveImage(page, image, out, images);
      } else {
        resolveLink(page, (Link) node, out);
      }
    }
  }

  private void resolveLink(String page, Link link, List<Violation> out) throws IOException {
    String destination = link.getDestination();
    if (isWebExternal(destination) || destination.toLowerCase(Locale.ROOT).startsWith("mailto:")) {
      return;
    }
    if (SCHEME.matcher(destination).find()) {
      report(out, "UNSAFE_URL", page, "a link with the '" + scheme(destination) + "' address is not allowed, so only its text is kept");
      unwrap(link);
      return;
    }
    if (destination.isEmpty()) {
      report(out, "BROKEN_LINK", page, "a link has no destination");
      unwrap(link);
      return;
    }

    int hash = destination.indexOf('#');
    String rawPath = hash < 0 ? destination : destination.substring(0, hash);
    String rawFragment = hash < 0 || hash == destination.length() - 1 ? null : destination.substring(hash + 1);

    // The path and the fragment are each decoded once, after the address is split at the first '#',
    // and what follows is exactly what an unencoded address would get.
    Decoded decodedPath = decode(rawPath);
    Decoded decodedFragment = rawFragment == null ? null : decode(rawFragment);
    String problem = decodedPath.problem() != null ? decodedPath.problem() : decodedFragment == null ? null : decodedFragment.problem();
    if (problem == null && !decodedPath.value().equals(rawPath) && (isWebExternal(decodedPath.value()) || hasScheme(decodedPath.value()))) {
      problem = "it decodes to an address with a scheme or a host";
    }
    if (problem != null) {
      report(out, "UNSAFE_URL", page, "the link '" + destination + "' is not allowed (" + problem + "), so only its text is kept");
      unwrap(link);
      return;
    }
    String path = decodedPath.value();
    String fragment = decodedFragment == null ? null : decodedFragment.value();

    if (path.isEmpty()) {
      if (fragment != null && anchors.get(page).contains(fragment)) {
        link.setDestination("#" + fragment);
      } else {
        report(out, "BROKEN_ANCHOR", page, "the link '" + destination + "' names no heading on this page");
        unwrap(link);
      }
      return;
    }

    String target = resolveRepoPath(page, path);
    if (target == null) {
      report(out, "LINK_ESCAPES_REPOSITORY", page, "the link '" + destination + "' leaves the repository, so it is not followed");
      unwrap(link);
      return;
    }
    if (path.endsWith("/")) {
      String index = pageNamed(target.isEmpty() ? "README.md" : target + "/README.md");
      if (index == null) {
        report(out, "BROKEN_LINK", page, "the link '" + destination + "' names a directory with no README page");
        unwrap(link);
        return;
      }
      target = index;
    } else {
      String named = pageNamed(target);
      if (named != null) {
        target = named;
      }
    }

    if (pages.contains(target)) {
      if (fragment != null && !anchors.get(target).contains(fragment)) {
        report(out, "BROKEN_ANCHOR", page, "the link '" + destination + "' names no heading in " + target);
        unwrap(link);
        return;
      }
      link.setDestination(PageUrls.relative(PageUrls.of(page), PageUrls.of(target)) + (fragment == null ? "" : "#" + fragment));
      return;
    }

    if (target.isEmpty()) {
      report(out, "BROKEN_LINK", page, "the link '" + destination + "' names the repository root, which is not a page");
      unwrap(link);
      return;
    }
    switch (policy.decide(target).kind()) {
      case SYMLINK -> {
        report(out, "SYMLINK_NOT_PUBLISHED", page, "the link '" + destination + "' goes through a symbolic link, which is never followed");
        unwrap(link);
      }
      case ESCAPES -> {
        report(out, "LINK_ESCAPES_REPOSITORY", page, "the link '" + destination + "' leaves the repository, so it is not followed");
        unwrap(link);
      }
      case EXCLUDED, OUTSIDE_ROOTS, ASSET -> {
        String shown = publishedSpelling(target);
        if (shown == null) {
          report(out, "BROKEN_LINK", page, "the link '" + destination + "' names no file that is published");
          unwrap(link);
        } else {
          asCodePath(link, shown);
        }
      }
      case UNTRACKED -> {
        report(out, "BROKEN_LINK", page, "the link '" + destination + "' names a file that is not tracked by git, so it is not published");
        unwrap(link);
      }
      case PAGE -> {
        report(out, "BROKEN_LINK", page, "the link '" + destination + "' names a page that is not part of this build");
        unwrap(link);
      }
    }
  }

  private void resolveImage(String page, Image image, List<Violation> out, Set<String> images) throws IOException {
    String destination = image.getDestination();
    if (isWebExternal(destination)) {
      report(out, "REMOTE_RESOURCE", page, "the image '" + destination + "' is loaded from another address, which the site never does");
      unwrap(image);
      return;
    }
    if (SCHEME.matcher(destination).find()) {
      report(out, "UNSAFE_URL", page, "an image with the '" + scheme(destination) + "' address is not allowed");
      unwrap(image);
      return;
    }

    int hash = destination.indexOf('#');
    String rawPath = hash < 0 ? destination : destination.substring(0, hash);
    Decoded decodedPath = decode(rawPath);
    if (decodedPath.problem() != null) {
      report(out, "UNSAFE_URL", page, "the image '" + destination + "' is not allowed (" + decodedPath.problem() + ")");
      unwrap(image);
      return;
    }
    String path = decodedPath.value();
    if (!path.equals(rawPath)) {
      if (isWebExternal(path)) {
        report(out, "REMOTE_RESOURCE", page, "the image '" + destination + "' decodes to an address that is loaded from elsewhere, which the site never does");
        unwrap(image);
        return;
      }
      if (hasScheme(path)) {
        report(out, "UNSAFE_URL", page, "the image '" + destination + "' decodes to an address with a scheme, which is not allowed");
        unwrap(image);
        return;
      }
    }
    String target = resolveRepoPath(page, path);
    if (target == null) {
      report(out, "LINK_ESCAPES_REPOSITORY", page, "the image '" + destination + "' leaves the repository, so it is not copied");
      unwrap(image);
      return;
    }
    if (target.isEmpty()) {
      report(out, "IMAGE_MISSING", page, "an image has no file");
      unwrap(image);
      return;
    }
    if (!PublicationPolicy.IMAGE_EXTENSIONS.contains(extension(target))) {
      report(out, "IMAGE_TYPE", page, "the image '" + destination + "' is not a png, jpg, jpeg, gif, svg, or webp file");
      unwrap(image);
      return;
    }

    switch (policy.decide(target).kind()) {
      case ESCAPES -> {
        report(out, "LINK_ESCAPES_REPOSITORY", page, "the image '" + destination + "' leaves the repository, so it is not copied");
        unwrap(image);
      }
      case SYMLINK -> {
        report(out, "SYMLINK_NOT_PUBLISHED", page, "the image '" + destination + "' goes through a symbolic link, so it is not copied");
        unwrap(image);
      }
      case EXCLUDED -> {
        report(out, "ASSET_EXCLUDED", page, "the image '" + destination + "' is in a hint, template, reference, or private directory, so it is not copied");
        unwrap(image);
      }
      case OUTSIDE_ROOTS -> {
        if (publishedSpelling(target) == null) {
          report(out, "IMAGE_MISSING", page, "the image '" + destination + "' is not a tracked file");
        } else {
          report(out, "ASSET_OUTSIDE_PUBLICATION_ROOT", page, "the image '" + destination + "' is outside the publication roots, so it is not copied");
        }
        unwrap(image);
      }
      case ASSET -> {
        String shown = publishedSpelling(target);
        if (shown == null) {
          report(out, "IMAGE_MISSING", page, "the image '" + destination + "' does not exist as a tracked file");
          unwrap(image);
        } else if (Files.size(repoRoot.resolve(shown)) > MAX_IMAGE_BYTES) {
          report(out, "IMAGE_TOO_LARGE", page, "the image '" + destination + "' is larger than 2 MiB");
          unwrap(image);
        } else {
          images.add(shown);
          image.setDestination(urlPath(PageUrls.relative(PageUrls.of(page), shown)));
        }
      }
      case PAGE, UNTRACKED -> {
        report(out, "IMAGE_MISSING", page, "the image '" + destination + "' does not exist as a tracked file");
        unwrap(image);
      }
    }
  }

  /**
   * The published page that {@code target} names, under the spelling it is published by, or {@code null}.
   * On a case-insensitive file system {@code ../DOCS/A.md} reaches the page {@code docs/a.md}; the link
   * must then go to that page, and an anchor is checked against its headings.
   */
  private String pageNamed(String target) {
    if (pages.contains(target)) {
      return target;
    }
    String canonical = policy.canonicalPath(target);
    return canonical != null && pages.contains(canonical) ? canonical : null;
  }

  /**
   * The repository path under which the file is published, or {@code null} if it is missing or not
   * tracked. The path is taken from the real file, so a differently spelled path (on a case-insensitive
   * file system) resolves to the spelling git tracks. Callers have already ruled out symbolic links.
   */
  private String publishedSpelling(String target) {
    Path file = repoRoot.resolve(target);
    try {
      if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
        return null;
      }
      Path real = file.toRealPath();
      if (!real.startsWith(realRoot)) {
        return null;
      }
      String canonical = slashed(realRoot.relativize(real));
      return tracked.contains(canonical) ? canonical : null;
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * The repository path a link or image names, relative to the repository root, or {@code null} if it
   * leaves the repository. A leading {@code /} is taken from the repository root.
   */
  static String resolveRepoPath(String page, String path) {
    List<String> segments = new ArrayList<>();
    if (!path.startsWith("/")) {
      int slash = page.lastIndexOf('/');
      if (slash >= 0) {
        for (String part : page.substring(0, slash).split("/")) {
          segments.add(part);
        }
      }
    }
    for (String part : path.split("/", -1)) {
      if (part.isEmpty() || part.equals(".")) {
        continue;
      }
      if (part.equals("..")) {
        if (segments.isEmpty()) {
          return null;
        }
        segments.remove(segments.size() - 1);
      } else {
        segments.add(part);
      }
    }
    return String.join("/", segments);
  }

  private static boolean hasScheme(String address) {
    return SCHEME.matcher(address).find() || address.toLowerCase(Locale.ROOT).startsWith("mailto:");
  }

  /** A path or fragment after percent-decoding, or what is wrong with its encoding. */
  record Decoded(String value, String problem) {}

  /**
   * Decodes {@code %xx} once, as UTF-8. Text without a {@code %} is returned unchanged. A {@code %}
   * that is not followed by two hex digits, bytes that are not UTF-8, a control character (NUL and
   * the line breaks included), and a backslash are refused, because none of them can be part of a
   * file name this site links to. A literal {@code %} is written {@code %25}; {@code +} stays a plus.
   * The decoded text is never decoded again, so {@code %252e} is the name {@code %2e}.
   */
  static Decoded decode(String text) {
    if (text.indexOf('%') < 0) {
      return new Decoded(text, null);
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    for (int i = 0; i < text.length(); ) {
      char c = text.charAt(i);
      if (c == '%') {
        boolean complete = i + 2 < text.length();
        int high = complete ? hex(text.charAt(i + 1)) : -1;
        int low = complete ? hex(text.charAt(i + 2)) : -1;
        if (high < 0 || low < 0) {
          return new Decoded(text, "a percent sign is not followed by two hex digits; write a literal percent sign as %25");
        }
        bytes.write(high * 16 + low);
        i += 3;
      } else {
        int codePoint = text.codePointAt(i);
        bytes.writeBytes(new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8));
        i += Character.charCount(codePoint);
      }
    }
    String decoded;
    try {
      decoded = StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes.toByteArray()))
          .toString();
    } catch (CharacterCodingException e) {
      return new Decoded(text, "the percent-encoded bytes are not valid UTF-8");
    }
    for (int i = 0; i < decoded.length(); i++) {
      char c = decoded.charAt(i);
      if (Character.isISOControl(c)) {
        return new Decoded(text, "it decodes to a control character");
      }
      if (c == '\\') {
        return new Decoded(text, "it decodes to a backslash");
      }
    }
    return new Decoded(decoded, null);
  }

  /** A repository path as the path of a URL: every byte outside letters, digits and {@code . _ ~ - /} is written as {@code %XX}. */
  private static String urlPath(String path) {
    StringBuilder b = new StringBuilder();
    for (byte value : path.getBytes(StandardCharsets.UTF_8)) {
      char c = (char) (value & 0xff);
      if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '~' || c == '-' || c == '/') {
        b.append(c);
      } else {
        b.append('%').append("0123456789ABCDEF".charAt(c >> 4)).append("0123456789ABCDEF".charAt(c & 15));
      }
    }
    return b.toString();
  }

  /** The value of an ASCII hex digit, or -1 (Character.digit would also accept digits of other scripts). */
  private static int hex(char c) {
    if (c >= '0' && c <= '9') {
      return c - '0';
    }
    if (c >= 'a' && c <= 'f') {
      return c - 'a' + 10;
    }
    if (c >= 'A' && c <= 'F') {
      return c - 'A' + 10;
    }
    return -1;
  }

  private void report(List<Violation> out, String code, String page, String message) {
    out.add(new Violation(code, repoRoot.resolve(page), message));
  }

  private static String scheme(String destination) {
    return destination.substring(0, destination.indexOf(':'));
  }

  private static String extension(String path) {
    int dot = path.lastIndexOf('.');
    return dot > path.lastIndexOf('/') ? path.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
  }

  /** Replaces a node by its children, so the text stays and the link or image does not. */
  private static void unwrap(Node node) {
    moveChildrenBefore(node);
    node.unlink();
  }

  /** Replaces a link by its text followed by the repository path, as code. */
  private static void asCodePath(Node link, String shown) {
    boolean hasText = link.getFirstChild() != null;
    moveChildrenBefore(link);
    if (hasText) {
      link.insertBefore(new Text(" "));
    }
    link.insertBefore(new Code(shown));
    link.unlink();
  }

  private static void moveChildrenBefore(Node node) {
    for (Node child = node.getFirstChild(); child != null; ) {
      Node next = child.getNext();
      node.insertBefore(child);
      child = next;
    }
  }

  private static String slashed(Path relative) {
    StringBuilder b = new StringBuilder();
    for (Path part : relative) {
      if (b.length() > 0) {
        b.append('/');
      }
      b.append(part);
    }
    return b.toString();
  }
}
