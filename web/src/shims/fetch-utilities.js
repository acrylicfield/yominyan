// Replaces Yomitan's ext/js/core/fetch-utilities.js, which reads extension files through chrome.*.
import templates from 'yomitan/templates-display.html';

const FILES = new Map([['/templates-display.html', templates]]);

/**
 * Returns a file of the extension that is part of the bundle.
 *
 * @param {string} url
 * @returns {Promise<string>}
 */
export async function fetchText(url) {
    const text = FILES.get(url);
    if (typeof text === 'undefined') { throw new Error(`Not in the bundle: ${url}`); }
    return text;
}
