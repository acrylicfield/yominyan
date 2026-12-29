import assert from 'node:assert/strict';
import {describe, it} from 'node:test';
import {fold} from '../src/highlight.js';

describe('fold', () => {
    // AccentsTest.kt has the same examples, because dictionaries store headwords folded by the app
    for (const [word, expected] of [
        ['ÁÄČĎÉÍĹĽŇÓÔŔŠŤÚÝŽ', 'aacdeillnoorstuyz'],
        ['áäčďéíĺľňóôŕšťúýž', 'aacdeillnoorstuyz'],
        ['Vianočný stromček', 'vianocny stromcek'],
        ['m\u030Cľ', 'ml'],
        ['Łódź, İzmir a straße', 'łodz, izmir a straße'],
    ]) {
        it(`turns ${word} into ${expected}`, () => {
            assert.equal(fold(word), expected);
        });
    }
});
