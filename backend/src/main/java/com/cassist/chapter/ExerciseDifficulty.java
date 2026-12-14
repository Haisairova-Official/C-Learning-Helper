package com.cassist.chapter;

public enum ExerciseDifficulty {
    BASIC("基础：只练所选考点，给一个明确的输入输出任务。无需另学算法、嵌套结构或复杂数据处理。"),
    STANDARD("标准：以所选考点为主，允许组合一个已学操作，并处理一个有意义的边界情况。"),
    ADVANCED("进阶：围绕同一考点组合条件、状态或边界，让学生需要推理；不靠拉长题面或堆砌输出增加难度。");
    final String guidance;
    ExerciseDifficulty(String guidance) { this.guidance = guidance; }
}
