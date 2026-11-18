package com.caissa.atlas.langchain4j.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * 教程章节 6 的示例工具集：数学计算。
 *
 * <p>要点：</p>
 * <ul>
 *   <li>{@code @Tool} 的描述会直接进入 ToolSpecification 的 description，
 *       是模型判断「何时调用」的唯一依据，必须写清适用场景；</li>
 *   <li>{@code @P} 描述参数语义，参数名尽量具体（a/b 不如 dividend/divisor 清晰）；</li>
 *   <li>方法抛异常时，默认会把异常抛给上层，可通过 toolExecutionErrorHandler 转为给模型看的文本。</li>
 * </ul>
 */
@Component
public class CalculatorTools {

    @Tool("计算两个整数的和。当用户需要做加法时调用。")
    public int add(@P("第一个加数") int a, @P("第二个加数") int b) {
        return a + b;
    }

    @Tool("计算两个数的差（a 减 b）。当用户需要做减法时调用。")
    public double subtract(@P("被减数") double a, @P("减数") double b) {
        return a - b;
    }

    @Tool("计算两个数的乘积。当用户需要做乘法或计算面积/总价时调用。")
    public double multiply(@P("乘数") double a, @P("被乘数") double b) {
        return a * b;
    }

    @Tool("计算两个数的商（a 除以 b）。当用户需要做除法时调用。除数不能为 0。")
    public double divide(@P("被除数") double a, @P("除数，不能为 0") double b) {
        if (b == 0) {
            // 故意抛异常：用于演示 toolExecutionErrorHandler 与 compensateOnToolErrors
            throw new ArithmeticException("除数不能为 0");
        }
        return a / b;
    }
}
