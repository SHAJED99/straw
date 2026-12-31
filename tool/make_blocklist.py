"""Makes the browser's list of ad and tracker hosts from EasyList and EasyPrivacy.

    python -I tool/make_blocklist.py easylist.txt easyprivacy.txt

The two files come from https://github.com/easylist/easylist (branch gh-pages). Only rules for whole
hosts are used, together with the exceptions that concern such a host; BlockList.kt reads the result.
The app does not know what kind of file a request is for, so an exception for scripts holds for all kinds:
it may let through a little more than the lists do, never less.
"""
import pathlib
import re
import sys

OUT = pathlib.Path(__file__).parent.parent / "android/app/src/main/assets/blocklist.txt"

# Google's player for adverts in videos. EasyList blocks it and allows it site by site. On every other
# site a player that waits for it, also one for live streams, would never start. The other one belongs
# to Stripe's payment pages.
KEEP = {"imasdk.googleapis.com", "m.stripe.com"}

# The lists refuse only the scripts and requests for data of these. What is left is a counting pixel.
# Not true for others with such a rule: chtbl.com also passes on the sound of podcasts.
WHOLE = {"google-analytics.com", "media.net"}

# Under these names everyone can have a site, so two of them have nothing to do with each other.
SHARED = {"amazonaws.com", "appspot.com", "b-cdn.net", "googlecode.com", "now.sh", "r2.dev", "workers.dev"}

HOST = re.compile(r"\|\|([a-z0-9.-]+)\^")
# Exceptions about hiding parts of a page mean nothing here.
NOT_HERE = {"elemhide", "generichide", "genericblock", "specifichide"}
# Names that countries give out sites under, such as example.co.uk.
SECOND = set("ac ad co com ed edu firm gen go gob gouv gov gr gv id in info ltd me mil ne net nom or org plc sch "
             "waw kiev nnov spb msk 4u".split())


def split(rule):
    """The address part of a rule and its options."""
    address, dollar, options = rule.rpartition("$")
    return (address, options.split(",")) if dollar else (rule, [])


def site_of(host):
    """The site a host belongs to: example.com or example.co.uk."""
    parts = host.split(".")
    short = len(parts) > 2 and len(parts[-1]) == 2 and parts[-2] in SECOND
    return ".".join(parts[-3 if short else -2:])


def read(paths):
    for path in paths:
        text = pathlib.Path(path).read_text(encoding="utf-8")
        if "! Title: Easy" not in text[:400]:
            sys.exit(f"{path} is not EasyList or EasyPrivacy")
        yield re.search(r"! Title: (.*)", text)[1] + " " + re.search(r"! Version: (\d+)", text)[1], [
            line for line in map(str.strip, text.splitlines())
            if line and line[0] not in "![" and not re.search(r"#[@?$%]*#", line)]


def main(paths):
    lists = list(read(paths))
    rules = [rule for _, some in lists for rule in some]
    block, popup, allow = {}, set(), set()

    for rule in rules:
        address, options = split(rule)
        match = None if rule.startswith("@@") else HOST.fullmatch(address)
        if not match or match[1] in KEEP or match[1].startswith("0."):
            continue
        host, kinds = match[1], set(options)
        # "Everywhere but on these sites".
        spared = next((o[7:].split("|") for o in options if o.startswith("domain=")), [])
        if spared and all(s.startswith("~") for s in spared):
            kinds = {o for o in kinds if not o.startswith("domain=")}
            if kinds <= {"third-party"}:
                allow.add((host, "", ",".join(sorted(s[1:] for s in spared))))
        if kinds <= {"third-party"} or host in WHOLE:
            block[host] = block.get(host, True) and "third-party" in kinds
        # "document" is a page of its own, such as a fake shop. Never closed when the user opens it.
        elif kinds <= {"third-party", "popup", "document"}:
            popup.add(host)

    def parents(host):
        parts = host.split(".")
        return {".".join(parts[i:]) for i in range(len(parts) - 1)}

    above = {id(hosts): {p for h in hosts for p in parents(h)} for hosts in (block, popup)}

    def listed(host, hosts):
        """An exception matters for a listed host, what is under it, and also when it names the host above."""
        return host in above[id(hosts)] or any(p in hosts for p in parents(host))

    # "third-party" also spares the other hosts of the same site, which the app cannot know.
    for host, others_only in block.items():
        if others_only and site_of(host) != host and site_of(host) not in SHARED:
            allow.add((host, "", site_of(host)))

    for rule in rules:
        if not rule.startswith("@@"):
            continue
        address, options = split(rule[2:])
        match = re.match(r"\|\|([a-z0-9.-]+)", address)
        if not match or NOT_HERE & set(options):
            continue
        host, rest = match[1], address[match.end():]
        sites = next((o[7:].split("|") for o in options if o.startswith("domain=")), [])
        only = sorted(s for s in sites if not s.startswith("~"))
        if sites and not only:
            continue
        # For the pages of the host's own site.
        if "~third-party" in options and not only:
            only = [site_of(host)]
        if "popup" in options:
            if listed(host, popup):
                allow.add(("popup:" + host, rest, ",".join(only)))
            if set(o for o in options if not o.startswith("domain=")) == {"popup"}:
                continue
        # A host written only in part, such as ads.example.*, names no single host.
        if host.endswith("."):
            continue
        if listed(host, block):
            allow.add((host, rest, ",".join(only)))

    # Read by their ends, neighbours look alike, which makes the packed file smaller.
    def order(hosts):
        return sorted(hosts, key=lambda h: h.split(".")[::-1])

    lines = ["! Hosts of adverts and trackers, made by tool/make_blocklist.py. Do not edit.",
             "! From " + " and ".join(name for name, _ in lists) + ", by the EasyList authors (https://easylist.to/).",
             "! Licence: GPL-3.0-or-later, https://easylist.to/pages/licence.html",
             "[allow]", *("\t".join(a) for a in sorted(allow)),
             "[popup]", *order(popup), "[block]", *order(block)]
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(block)} hosts, {len(popup)} for pop-ups, {len(allow)} exceptions, {OUT.stat().st_size} bytes")


main(sys.argv[1:])
