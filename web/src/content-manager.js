/**
 * Yomitan's `DisplayContentManager` for this page: links inside entries start a new lookup, links
 * to websites open in the browser, and media stays an empty placeholder.
 */
export class ContentManager {
    /** @param {(query: string) => void} openQuery */
    constructor(openQuery) {
        this._openQuery = openQuery;
    }

    loadMedia() {}

    /**
     * @param {HTMLAnchorElement} element
     * @param {string} href
     * @param {boolean} internal whether the link leads to another lookup
     */
    prepareLink(element, href, internal) {
        if (!internal) {
            // a dictionary's "javascript:" link would run with the page's access to the app
            if (/^https?:/i.test(href)) { element.href = href; }
            return;
        }

        element.href = href;

        element.addEventListener('click', (event) => {
            event.preventDefault();
            const query = new URLSearchParams(href.slice(href.indexOf('?'))).get('query');
            if (query) { this._openQuery(query); }
        });
    }
}
