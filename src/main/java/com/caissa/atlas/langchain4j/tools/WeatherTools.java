package com.caissa.atlas.langchain4j.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 教程章节 6 的示例工具集：天气查询（返回 mock 数据，不依赖外部 API）。
 *
 * <p>演示两类返回结构：</p>
 * <ul>
 *   <li>返回 POJO —— 会被 JSON 序列化后交给模型；</li>
 *   <li>返回 {@code List<POJO>} —— 模型可做汇总、对比。</li>
 * </ul>
 */
@Component
public class WeatherTools {

    private static final Map<String, WeatherReport> MOCK = Map.of(
            "北京", new WeatherReport("北京", "晴", 18, 30, "北风 3 级"),
            "上海", new WeatherReport("上海", "小雨", 22, 27, "东南风 2 级"),
            "广州", new WeatherReport("广州", "多云", 25, 33, "南风 2 级"),
            "深圳", new WeatherReport("深圳", "雷阵雨", 26, 32, "西南风 3 级"));

    @Tool("查询指定城市的当前天气。当用户询问某个城市天气如何时调用。数据为演示用模拟数据。")
    public WeatherReport getWeather(@P("城市名称，例如：北京") String city) {
        return MOCK.getOrDefault(city, new WeatherReport(city, "未知", 0, 0, "无数据"));
    }

    @Tool("查询多个城市的天气并返回列表。当用户需要对比多个城市天气时调用。")
    public List<WeatherReport> getWeatherBatch(@P("城市名称列表，用逗号分隔，例如：北京,上海") String cities) {
        return List.of(cities.split(",")).stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(city -> MOCK.getOrDefault(city, new WeatherReport(city, "未知", 0, 0, "无数据")))
                .toList();
    }

    @Tool("把摄氏度换算成华氏度。当用户明确要求华氏度时调用。")
    public double celsiusToFahrenheit(@P("摄氏度数值") double celsius) {
        return celsius * 9 / 5 + 32;
    }

    public record WeatherReport(String city, String condition, int minTemp, int maxTemp, String wind) {
    }
}
