package vn.gastroai.be.application.support;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class FoodNamesTest {
    @Test
    void separatesCommonPunctuationAndPastedBulletLists() {
        assertEquals(List.of("Phở bò", "Cơm gà", "Canh rau", "Sữa chua", "Đậu phụ", "Bánh mì", "Chuối"),
                FoodNames.parse("Phở bò. Cơm gà / Canh rau + Sữa chua | Đậu phụ\n• Bánh mì\n• Chuối"));
        assertEquals(List.of("Cơm", "Canh", "Sữa", "Chuối", "Táo"), FoodNames.parse("Cơm，Canh；Sữa。Chuối、Táo"));
    }

    @Test
    void preservesNumericPunctuationAndParentheticalNotes() {
        List<String> dishes = List.of("Sữa 1.5% béo", "Sữa 1,5% béo", "1/2 quả táo", "Sữa chua (ít đường; 1/2 hộp)", "Bánh mì pa-tê");
        assertEquals(dishes, FoodNames.parse(String.join(". ", dishes)));
        assertEquals(dishes, FoodNames.parse(FoodNames.canonicalDescription(String.join(". ", dishes))));
    }

    @Test
    void evidenceAndCountsUseTheSameDishBoundaries() {
        String description = "Sữa chua. Cơm gà / SUA CHUA • Sữa 1.5% béo";
        assertEquals(3, FoodNames.parse(description).size());
        assertTrue(FoodNames.contains(description, "sữa chua"));
        assertFalse(FoodNames.contains(description, "sữa"));
        assertThrows(IllegalArgumentException.class, () -> FoodNames.canonicalDescription(".,;/+|•"));
    }
}
