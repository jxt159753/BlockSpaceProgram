import re
import sys
import unicodedata
from pathlib import Path, PurePosixPath
from urllib.parse import unquote, urlsplit


ROOT = Path(__file__).resolve().parents[2]
WIKI = ROOT / "wiki"
REPOSITORY = "/jxt159753/BlockSpaceProgram"
RESOURCES = ROOT / "src/main/resources"
ITEM_INDEX = "方块与物品"
RELATED_HEADING = "相关方块和物品"
PROCEDURAL_TANK = "程序化储箱"
FENCE = re.compile(r"^ {0,3}(\x60{3,}|~{3,})(.*)$")
HEADING = re.compile(r"^ {0,3}#{1,6}\s+(.+?)(?:\s+#+\s*)?$")
INLINE_CODE = re.compile(r"(\x60+).*?\1")
BOLD = re.compile(r"(\*\*|__)(.+?)\1")
ITEM_ID = re.compile(r"`(blockspaceprogram:[a-z0-9_./-]+)`")
LINK = re.compile(
    r"(?P<image>!)?\[(?P<label>[^\]\n]*)\]\(\s*"
    r"(?:<(?P<angle>[^>\n]+)>|(?P<plain>[^\s)]+))"
    r"""(?:\s+["'][^)\n]*["'])?\s*\)"""
)


def markdown_lines(page):
    fence = None
    for number, line in enumerate(page.read_text(encoding="utf-8").splitlines(), start=1):
        match = FENCE.match(line)
        if match:
            marker, rest = match.groups()
            if fence is None:
                fence = marker
                continue
            if marker.startswith(fence) and not rest.strip():
                fence = None
                continue
        if fence is None:
            yield number, line


def heading_anchors(lines):
    anchors = set()
    for _, line in lines:
        heading = HEADING.match(line)
        if not heading:
            continue
        title = LINK.sub(r"\g<label>", heading[1]).strip().lower()
        slug = "".join(
            "-" if char == " " else char
            for char in title
            if char in " -_" or unicodedata.category(char)[0] in "LMN"
        )
        anchor = slug
        suffix = 1
        while anchor in anchors:
            anchor = f"{slug}-{suffix}"
            suffix += 1
        anchors.add(anchor)
    return anchors


def wiki_target(link, current_page):
    if link["image"]:
        return None
    try:
        url = urlsplit(link["angle"] or link["plain"])
    except ValueError:
        return None  # Reported by the general link check.
    path = unquote(url.path)
    if url.scheme or url.netloc or path.startswith("/"):
        wiki_url = f"{REPOSITORY}/wiki"
        if (url.scheme not in ("", "https", "http")
                or url.netloc.lower() not in ("", "github.com")
                or (path != wiki_url and not path.startswith(f"{wiki_url}/"))):
            return None
        path = path.removeprefix(wiki_url).lstrip("/") or "Home"
    return path or current_page, unquote(url.fragment)


def read_item_index(lines, failures):
    items = {}
    indexed_ids = {}
    procedural_tank = False
    index_path = f"wiki/{ITEM_INDEX}.md"
    for number, line in lines:
        line = line.strip()
        if not line.startswith("|"):
            continue
        cells = [cell.strip() for cell in line.strip("|").split("|")]
        if cells == ["名称", "ID", "用途"] or all(re.fullmatch(r":?-+:?", cell) for cell in cells):
            continue
        location = f"{index_path}:{number}"
        link = LINK.fullmatch(cells[0])
        target = wiki_target(link, ITEM_INDEX) if link else None
        if len(cells) != 3 or not target or target[0] == ITEM_INDEX:
            failures.append(f"{location}: expected an item name linking to its Wiki page, an ID, and a use")
            continue
        name = BOLD.sub(r"\2", link["label"])
        if name in items:
            failures.append(f"{location}: duplicate item name {name}")
        items[name] = target
        if cells[1] == "—" and name == PROCEDURAL_TANK:
            procedural_tank = True
        elif match := ITEM_ID.fullmatch(cells[1]):
            item_id = match[1]
            if item_id in indexed_ids:
                failures.append(f"{location}: duplicate item ID {item_id} (first listed on line {indexed_ids[item_id]})")
            else:
                indexed_ids[item_id] = number
        else:
            failures.append(f"{location}: invalid item ID {cells[1]}")
    if not procedural_tank:
        failures.append(f"{index_path}: missing {PROCEDURAL_TANK} row with ID —")
    return items, indexed_ids


def check_item_coverage(indexed_ids, failures):
    model_dir = RESOURCES / "assets/blockspaceprogram/models/item"
    template_dir = RESOURCES / "data/blockspaceprogram/part_template"
    expected = {
        f"blockspaceprogram:{path.relative_to(directory).with_suffix('').as_posix()}": path.relative_to(ROOT)
        for directory in (model_dir, template_dir)
        for path in directory.rglob("*.json")
    }
    index_path = f"wiki/{ITEM_INDEX}.md"
    for item_id in sorted(expected.keys() - indexed_ids.keys()):
        failures.append(f"{index_path}: missing item ID {item_id} ({expected[item_id]})")
    for item_id in sorted(indexed_ids.keys() - expected.keys()):
        failures.append(f"{index_path}:{indexed_ids[item_id]}: unknown item ID {item_id}")


def check_first_mentions(page, lines, items, failures):
    linked = set()
    reported = set()

    def check_text(text, number):
        for match in BOLD.finditer(text):
            name = match[2]
            target = items.get(name)
            if target and target[0] != page and target not in linked and name not in reported:
                failures.append(f"wiki/{page}.md:{number}: first bold mention of {name} needs a link to its item page")
                reported.add(name)

    for number, line in lines:
        if HEADING.match(line):
            continue
        line = INLINE_CODE.sub("", line)
        start = 0
        for link in LINK.finditer(line):
            check_text(line[start:link.start()], number)
            start = link.end()
            if link["image"]:
                continue
            if target := wiki_target(link, page):
                linked.update((target, (target[0], "")))
            check_text(link["label"], number)
        check_text(line[start:], number)


def check_related_items(sources, item_pages, failures):
    related = {}
    for page in sorted(item_pages & sources.keys()):
        in_section = False
        edges = {}
        for number, line in sources[page]:
            if heading := HEADING.match(line):
                in_section = heading[1] == RELATED_HEADING
            if not in_section:
                continue
            for link in LINK.finditer(INLINE_CODE.sub("", line)):
                if (target := wiki_target(link, page)) and target[0] in item_pages and target[0] != page:
                    edges.setdefault(target[0], number)
        if not edges:
            failures.append(f"wiki/{page}.md: {RELATED_HEADING} must link to another item page")
        related[page] = edges
    for page, edges in related.items():
        for target, number in edges.items():
            if target in related and page not in related[target]:
                failures.append(f"wiki/{page}.md:{number}: missing reciprocal link in wiki/{target}.md"
                                f" under {RELATED_HEADING} (back to {page})")


def link_error(link, current_page, pages):
    destination = link["angle"] or link["plain"]
    url = urlsplit(destination)
    path = unquote(url.path)
    fragment = unquote(url.fragment)

    if url.scheme or url.netloc or path.startswith("/"):
        if url.scheme not in ("", "https", "http") or url.netloc.lower() not in ("", "github.com"):
            return None
        if path.startswith(f"{REPOSITORY}/blob/"):
            _, _, source_file = path.removeprefix(f"{REPOSITORY}/blob/").partition("/")
            if source_file.startswith("docs/") and not (ROOT / source_file).is_file():
                return f"missing reference document {source_file}"
            return None
        wiki_url = f"{REPOSITORY}/wiki"
        if path != wiki_url and not path.startswith(f"{wiki_url}/"):
            return None
        path = path.removeprefix(wiki_url).lstrip("/") or "Home"

    if link["image"]:
        image_path = PurePosixPath(path)
        if not link["label"].strip():
            return "missing image alt text"
        if not image_path.parts or image_path.parts[0] != "images" or ".." in image_path.parts:
            return f"image must be under wiki/images: {destination}"
        if not (WIKI / image_path).is_file():
            return f"missing image {destination}"
        return None

    target = path or current_page
    if target not in pages:
        return f"missing Wiki page {destination}"
    if fragment and fragment not in pages[target]:
        return f"missing anchor {destination}"
    return None


def main():
    sources = {page.stem: list(markdown_lines(page)) for page in sorted(WIKI.glob("*.md"))}
    if not sources:
        print("No Markdown pages found in wiki/", file=sys.stderr)
        return 1
    pages = {name: heading_anchors(lines) for name, lines in sources.items()}
    failures = []
    for name, lines in sources.items():
        for number, line in lines:
            for link in LINK.finditer(INLINE_CODE.sub("", line)):
                try:
                    problem = link_error(link, name, pages)
                except ValueError as error:
                    problem = str(error)
                if problem:
                    failures.append(f"wiki/{name}.md:{number}: {problem}")
    items, indexed_ids = read_item_index(sources.get(ITEM_INDEX, ()), failures)
    check_item_coverage(indexed_ids, failures)
    for name, lines in sources.items():
        check_first_mentions(name, lines, items, failures)
    check_related_items(sources, {target[0] for target in items.values()}, failures)
    if failures:
        print("\n".join(failures), file=sys.stderr)
        return 1
    print(f"Checked Wiki links in {len(pages)} Markdown files and {len(items)} item index entries")
    return 0


if __name__ == "__main__":
    sys.exit(main())
