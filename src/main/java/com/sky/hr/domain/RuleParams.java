package com.sky.hr.domain;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * 人事规则参数（纯逻辑入参，默认值=日本劳动法演示口径，服务层由 HrProperties 覆盖）。
 * 为什么参数外置：割増率/36協定上限/覆盖率人数是就業規則与労使協定事项，
 * 改参数不应改代码；纯逻辑类只认本对象，单测可传任意参数验证边界。
 */
public class RuleParams {
    /** 法定労働時間：1日8h=480分，超分=残業。 */
    public int dailyRegularMinutes = 480;
    /** 法定労働時間：1週40h=2400分，超分=週残業（月次集计再分类）。 */
    public int weeklyRegularMinutes = 2400;
    /** 深夜时段 [22:00, 05:00)。 */
    public int nightStartHour = 22;
    public int nightEndHour = 5;
    /** 法定休日星期（ISO：1=周一..7=周日，演示周日）。 */
    public int holidayDayOfWeek = 7;
    /** 休憩：劳动>6h 须45分，>8h 须60分（労基法34条）。 */
    public int breakThreshold1Minutes = 360;
    public int breakRequired1Minutes = 45;
    public int breakThreshold2Minutes = 480;
    public int breakRequired2Minutes = 60;
    /** 连续出勤警告阈值：>6天（第7天起警告）。 */
    public int consecutiveWarnDays = 6;
    /** 36協定演示上限：月残業45h / 年360h（分）。 */
    public int monthlyOvertimeLimitMinutes = 2700;
    public int yearlyOvertimeLimitMinutes = 21600;
    /** 未成年深夜禁止年龄线（満18歳未満）。 */
    public int minorAge = 18;
    /** 覆盖率统计时段与各小时所需人数。 */
    public int openHour = 9;
    public int closeHour = 23;
    public Map<Integer, Integer> requiredByHour = defaultRequired();

    /** 割増：残業1.25 / 深夜+0.25叠加 / 休日1.35。 */
    public BigDecimal overtimeRate = new BigDecimal("1.25");
    public BigDecimal nightPremium = new BigDecimal("0.25");
    public BigDecimal holidayRate = new BigDecimal("1.35");
    /** 月薪折算时薪分母（演示160h）。 */
    public BigDecimal monthlyStandardHours = new BigDecimal("160");

    private static Map<Integer, Integer> defaultRequired() {
        Map<Integer, Integer> m = new HashMap<>();
        for (int h = 9; h < 23; h++) m.put(h, 2);
        for (int h : new int[]{11, 12, 13, 17, 18, 19, 20}) m.put(h, 3);
        return m;
    }

    /** 按营业时段/通常人数/高峰人数/高峰时段串重建覆盖率表（服务层配置注入用）。 */
    public void applyCoverage(int open, int close, int defaultRequired, int peakRequired, String peakHours) {
        this.openHour = open;
        this.closeHour = close;
        Map<Integer, Integer> m = new HashMap<>();
        for (int h = open; h < close; h++) m.put(h, defaultRequired);
        if (peakHours != null) {
            for (String band : peakHours.split(",")) {
                String[] se = band.trim().split("-");
                if (se.length != 2) continue;
                try {
                    int s = Integer.parseInt(se[0].trim());
                    int e = Integer.parseInt(se[1].trim());
                    for (int h = s; h < e; h++) m.put(h, peakRequired);
                } catch (NumberFormatException ignore) {
                    // 配置写错时忽略该段，不因覆盖率参数拖垮排班校验
                }
            }
        }
        this.requiredByHour = m;
    }
}
