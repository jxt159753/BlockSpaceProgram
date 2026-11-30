import re
import sys
import unicodedata
from pathlib import Path, PurePosixPath
from urllib.parse import unquote, urlsplit


ROOT = Path(__file__).resolve().parents[2]
WIKI = ROOT / "wiki"
REPOSITORY = "/jxt159753/BlockSpaceProgram"
FENCE = re.compile(r"^ {0,3}(\x60{3,}|~{3,})(.*)$")
HEADING = re.compile(r"^ {0,3}#{1,6}\s+(.+?)(?:\s+#+\s*)?$")
INLINE_CODE = re.compile(r"(\x60+).*?\1")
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
    if failures:
        print("\n".join(failures), file=sys.stderr)
        return 1
    print(f"Checked Wiki links in {len(pages)} Markdown files")
    return 0


if __name__ == "__main__":
    sys.exit(main())
