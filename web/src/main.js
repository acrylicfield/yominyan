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

/** Common words, one of which has an entry in nearly every dictionary. */
const WARM_UP_TEXTS = ['книга', '你好', '사람', 'book'];

let latestLookup = 0;

/** Lets the calls run that the app has already made. */
function nextMessage() {
    return new Promise((resolve) => {
        const {port1, port2} = new MessageChannel();
        port1.onmessage = () => {
            port1.close();
            resolve();
        };
        port2.postMessage(null);
    });
}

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
            await nextMessage();
            if (current !== latestLookup) { return; }

            const results = await lookup.find(text, direction);
            if (current === latestLookup) { await page.show(results); }
        } catch (error) {
            report(error);
        }
    },

    /**
     * Looks words up without showing them, while nobody waits for a lookup. The code then has run
     * once and the dictionaries are open, which makes the next lookup faster.
     */
    async warmUp() {
        try {
            await ready;
            for (const text of WARM_UP_TEXTS) {
                await nextMessage();
                if (latestLookup > 0) { return; }
                page.rehearse(await lookup.find(text));
            }
        } catch (error) {
            report(error);
        }
    },

    /** Reads dictionaries, styles and settings again after they changed. */
    refresh() {
        void ready.then(() => {
            bridge.refresh();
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
