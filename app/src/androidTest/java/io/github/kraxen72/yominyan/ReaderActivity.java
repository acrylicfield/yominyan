package io.github.kraxen72.yominyan;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.widget.TextView;

/**
 * A page of a book with one word selected. It runs in the test APK's own process, which has no
 * Kotlin library, so it is written in Java.
 */
public class ReaderActivity extends Activity {

    public static final String SELECTED_WORD = "семьи";

    /** The opening of Leo Tolstoy's Anna Karenina, which is in the public domain. */
    private static final String TEXT =
        "Все счастливые семьи похожи друг на друга, каждая несчастливая семья несчастлива по-своему.\n\n"
            + "Все смешалось в доме Облонских. Жена узнала, что муж был в связи с бывшею в их доме "
            + "француженкою-гувернанткой, и объявила мужу, что не может жить с ним в одном доме.\n\n"
            + "Положение это продолжалось уже третий день и мучительно чувствовалось и самими супругами, "
            + "и всеми членами семьи, и домочадцами. Все члены семьи и домочадцы чувствовали, что нет "
            + "смысла в их сожительстве и что на каждом постоялом дворе случайно сошедшиеся люди более "
            + "связаны между собой, чем они, члены семьи и домочадцы Облонских.";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SpannableString text = new SpannableString(TEXT);
        int start = TEXT.indexOf(SELECTED_WORD);
        text.setSpan(new BackgroundColorSpan(Color.rgb(38, 92, 153)), start, start + SELECTED_WORD.length(), 0);

        TextView page = new TextView(this);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        page.setPadding(padding, 3 * padding, padding, padding);
        page.setTextSize(20);
        page.setLineSpacing(0, 1.3f);
        page.setTextColor(Color.rgb(220, 220, 220));
        page.setBackgroundColor(Color.rgb(24, 24, 24));
        page.setText(text);
        setContentView(page);
    }
}
