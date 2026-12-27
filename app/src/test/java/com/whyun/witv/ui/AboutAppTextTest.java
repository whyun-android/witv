package com.whyun.witv.ui;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;

import com.whyun.witv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Locale;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class AboutAppTextTest {
    @Test
    public void chineseAboutTextIncludesBuildDetailsAndProjectInformation() {
        assertEquals("版本：1.7.0 (10)\n构建时间：2026-12-27 10:00:00\n应用 ID：com.whyun.witv"
                        + "\n\n开发者：yunnysunny\n开源协议：MIT"
                        + "\n\n官网：\nhttps://witv.pages.dev/\nGitHub：\nhttps://github.com/whyun-android/witv",
                aboutBody(Locale.SIMPLIFIED_CHINESE));
    }

    @Test
    public void englishAboutTextIncludesBuildDetailsAndProjectInformation() {
        assertEquals("Version: 1.7.0 (10)\nBuilt: 2026-12-27 10:00:00\nApp ID: com.whyun.witv"
                        + "\n\nDeveloper: yunnysunny\nLicense: MIT"
                        + "\n\nWebsite:\nhttps://witv.pages.dev/\nGitHub:\nhttps://github.com/whyun-android/witv",
                aboutBody(Locale.ENGLISH));
    }

    private String aboutBody(Locale locale) {
        Context context = RuntimeEnvironment.getApplication();
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);
        return context.createConfigurationContext(config).getString(
                R.string.about_app_body_format, "1.7.0 (10)", "2026-12-27 10:00:00", "com.whyun.witv");
    }
}
