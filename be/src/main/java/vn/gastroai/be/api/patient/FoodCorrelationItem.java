package vn.gastroai.be.api.patient;

/**
 * UC0022 - 1 món ăn nguyên tên và mức độ hay đi kèm triệu chứng của nó trong khoảng thời gian
 * phân tích. correlationPercent = timesWithSymptom / timesEaten * 100.
 */
public record FoodCorrelationItem(
        String foodKeyword, // Whole dish display name; field name retained for API compatibility.
        long timesEaten,
        long timesWithSymptom,
        double correlationPercent) {
}
