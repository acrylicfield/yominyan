const WORD = /[\p{Letter}\p{Mark}\p{Number}]+/gu;

/**
 * Wraps every occurrence of the forms in the node's text in `<mark>`. Matches whole words, and
 * ignores case and diacritics, as the search in definitions does. When no form occurs as a phrase,
 * marks the single words of the first form.
 *
 * @param {Element} node
 * @param {string[]} forms
 */
export function highlight(node, forms) {
    const phrases = forms.map(splitWords);
    if (markPhrases(node, phrases)) { return; }
    markPhrases(node, phrases[0].map((word) => [word]));
}

/** @returns {boolean} whether anything was marked */
function markPhrases(node, phrases) {
    const walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT);
    const textNodes = [];
    while (walker.nextNode()) { textNodes.push(walker.currentNode); }

    let marked = false;
    for (const textNode of textNodes) {
        const ranges = findPhrases(textNode.data, phrases);
        // from the end, so earlier offsets stay valid
        for (const {start, end} of ranges.reverse()) {
            const range = document.createRange();
            range.setStart(textNode, start);
            range.setEnd(textNode, end);
            range.surroundContents(document.createElement('mark'));
            marked = true;
        }
    }
    return marked;
}

/** Finds where the phrases occur in the text, without overlaps. */
function findPhrases(text, phrases) {
    const words = [...text.matchAll(WORD)].map((match) => ({
        word: fold(match[0]),
        start: match.index,
        end: match.index + match[0].length,
    }));

    const ranges = [];
    let i = 0;
    while (i < words.length) {
        const phrase = phrases.find((parts) => parts.length > 0 && parts.every((part, offset) => words[i + offset]?.word === part));
        if (typeof phrase === 'undefined') {
            ++i;
            continue;
        }
        ranges.push({start: words[i].start, end: words[i + phrase.length - 1].end});
        i += phrase.length;
    }
    return ranges;
}

function splitWords(text) {
    return (text.match(WORD) ?? []).map(fold);
}

/**
 * Removes what the search in definitions ignores: diacritics and case. `fold` in Accents.kt must
 * return the same, because dictionaries store headwords that way.
 */
export function fold(word) {
    return word.normalize('NFD').replace(/\p{Mark}/gu, '').toLowerCase();
}
