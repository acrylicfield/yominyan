import {Bridge} from './bridge.js';
import {Lookup} from './lookup.js';
import {ResultsPage} from './results-page.js';

const bridge = new Bridge(window.YominyanBridge);
const page = new ResultsPage(bridge);
const lookup = new Lookup(bridge);
const ready = page.prepare();

/** Writes an error to the app's log, because the page has no console anyone reads. */
function report(error) {
    bridge.log(error.stack ?? String(error));
}

let latestLookup = 0;

/** What Kotlin calls (ResultsPage.kt). */
window.yominyan = {
    /**
     * Looks the text up and shows the results. A newer call replaces an unfinished one.
     *
     * @param {string} text
     * @param {string} direction `auto`, or a direction from languages.js
     */
    async lookup(text, direction) {
        const current = ++latestLookup;
        try {
            await ready;
            const results = await lookup.find(text, direction);
            if (current === latestLookup) { await page.show(results); }
        } catch (error) {
            report(error);
        }
    },

    /** Reads dictionaries, styles and settings again after they changed. */
    refresh() {
        void ready.then(() => {
            lookup.refresh();
            page.refresh();
        }).catch(report);
    },

    /** Answers a request that the page made through the bridge. */
    finishRequest(id, result) {
        bridge.finishRequest(id, result);
    },

    /** Reads the theme and the background color again. */
    refreshAppearance() {
        page.refreshAppearance();
    },
};
