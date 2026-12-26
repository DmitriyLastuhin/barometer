package com.noillicedert.davlenie;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.widget.TextView;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Превращает обычные веб-адреса в тексте в кликабельные ссылки. */
public final class Links {
    private static final Pattern WEB_URL = Pattern.compile("https?://[^\\s<>]+");

    private Links() {
    }

    public static void makeClickable(TextView view) {
        if (view == null) {
            return;
        }
        CharSequence text = view.getText();
        if (text == null || text.length() == 0) {
            return;
        }
        SpannableStringBuilder builder = new SpannableStringBuilder(text);
        Matcher matcher = WEB_URL.matcher(builder);
        boolean found = false;
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            while (end > start && isTrailingPunctuation(builder.charAt(end - 1))) {
                end--;
            }
            if (end > start) {
                builder.setSpan(new URLSpan(builder.subSequence(start, end).toString()),
                        start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                found = true;
            }
        }
        if (!found) {
            return;
        }
        view.setText(builder);
        view.setMovementMethod(LinkMovementMethod.getInstance());
        view.setLinksClickable(true);
    }

    private static boolean isTrailingPunctuation(char c) {
        return c == '.' || c == ',' || c == ';' || c == ':' || c == '!' || c == '?'
                || c == ')' || c == ']' || c == '>' || c == '»';
    }
}
