// Adjusts an entry's layout after it is on the page, because it has to measure it.

/** Shrinks each headword that is wider than the entry until it fits on one line. */
export function fitHeadwords(entry) {
    const available = getContentWidth(entry);
    // a page that is not on the screen has no width to fit into
    if (available <= 0) { return; }
    for (const term of entry.querySelectorAll('.headword-term')) {
        // measured at the stylesheet's size, also when fitted to another width before
        term.style.fontSize = '';
        const width = term.getBoundingClientRect().width;
        if (width <= available) { continue; }

        const fontSize = Number.parseFloat(getComputedStyle(term).fontSize);
        // rounded down, so the shrunk headword cannot overflow by a fraction of a pixel
        term.style.fontSize = `${Math.floor(fontSize * available / width * 100) / 100}px`;
    }
}

function getContentWidth(element) {
    const style = getComputedStyle(element);
    return element.clientWidth - Number.parseFloat(style.paddingLeft) - Number.parseFloat(style.paddingRight);
}
