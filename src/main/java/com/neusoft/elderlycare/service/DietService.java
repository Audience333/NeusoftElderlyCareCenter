package com.neusoft.elderlycare.service;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.RowUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 营养师/膳食管理员：饮食偏好、菜品库、膳食日历（复用现有 customerpreference/food/meal 表）
 */
@Service
public class DietService {

    private final JdbcTemplate jdbc;

    public DietService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> customers() {
        return RowUtil.normalize(jdbc.queryForList(
                "SELECT c.id, c.customer_name AS customerName, c.room_no AS roomNo FROM customer c WHERE c.is_deleted = 0 AND EXISTS (SELECT 1 FROM stay s WHERE s.customer_id = c.id AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')) ORDER BY c.id"));
    }

    public List<Map<String, Object>> preferences(String customerName) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT cp.id, cp.customer_id AS customerId, c.customer_name AS customerName, c.room_no AS roomNo, b.bed_no AS bedNo, " +
                        "cp.preferences, cp.attention, cp.remark FROM customerpreference cp JOIN customer c ON c.id = cp.customer_id " +
                        "LEFT JOIN bed b ON b.id = c.bed_id WHERE (cp.is_deleted IS NULL OR cp.is_deleted = 0) AND c.is_deleted = 0 ");
        if (StringUtils.hasText(customerName)) {
            sql.append(" AND c.customer_name LIKE ? ");
            args.add("%" + customerName.trim() + "%");
        }
        sql.append(" ORDER BY cp.id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> savePreference(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        Integer customerId = toInt(body.get("customerId"));
        String preferences = text(body.get("preferences"));
        String attention = text(body.get("attention"));
        String remark = text(body.get("remark"));
        if (id != null) {
            jdbc.update("UPDATE customerpreference SET preferences=?, attention=?, remark=?, is_deleted=0 WHERE id=?", preferences, attention, remark, id);
            return preferences(null).stream().filter(p -> Integer.valueOf(id).equals(p.get("id"))).findFirst()
                    .orElseThrow(() -> new BusinessException(404, "饮食偏好记录不存在"));
        }
        if (customerId == null) {
            throw new BusinessException(400, "请选择客户");
        }
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM stay WHERE customer_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL')", Integer.class, customerId);
        if (count == null || count == 0) {
            throw new BusinessException(404, "客户不存在");
        }
        jdbc.update("INSERT INTO customerpreference(customer_id, preferences, attention, remark, is_deleted) VALUES(?,?,?,?,0)",
                customerId, preferences, attention, remark);
        return preferences(null).stream().filter(p -> Integer.valueOf(customerId).equals(p.get("customerId"))).reduce((a, b) -> b)
                .orElse(null);
    }

    public List<Map<String, Object>> foods(String name, String type) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT id, food_name AS foodName, food_type AS foodType, price, is_halal AS isHalal, food_img AS foodImg FROM food WHERE 1=1 ");
        if (StringUtils.hasText(name)) {
            sql.append(" AND food_name LIKE ? ");
            args.add("%" + name.trim() + "%");
        }
        if (StringUtils.hasText(type)) {
            sql.append(" AND food_type = ? ");
            args.add(type.trim());
        }
        sql.append(" ORDER BY id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveFood(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String name = text(body.get("foodName"));
        String type = text(body.get("foodType"));
        String priceStr = text(body.get("price"));
        if (!StringUtils.hasText(name) || !StringUtils.hasText(type)) {
            throw new BusinessException(400, "食品名称和类型不能为空");
        }
        BigDecimal price;
        try {
            price = priceStr == null ? BigDecimal.ZERO : new BigDecimal(priceStr);
        } catch (Exception e) {
            throw new BusinessException(400, "价格格式不正确");
        }
        Integer isHalal = "1".equals(String.valueOf(body.get("isHalal"))) || Boolean.TRUE.equals(body.get("isHalal")) ? 1 : 0;
        String foodImg = text(body.get("foodImg"));
        if (id != null) {
            jdbc.update("UPDATE food SET food_name=?, food_type=?, price=?, is_halal=?, food_img=? WHERE id=?", name, type, price, isHalal, foodImg, id);
            return foods(null, null).stream().filter(f -> Integer.valueOf(id).equals(f.get("id"))).findFirst().orElse(null);
        }
        jdbc.update("INSERT INTO food(food_name, food_type, price, is_halal, food_img) VALUES(?,?,?,?,?)", name, type, price, isHalal, foodImg);
        Integer newId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        return foods(null, null).stream().filter(f -> Integer.valueOf(newId).equals(f.get("id"))).findFirst().orElse(null);
    }

    public void deleteFood(Integer id) {
        Integer used = jdbc.queryForObject("SELECT COUNT(*) FROM meal WHERE food_id = ? AND (is_deleted IS NULL OR is_deleted = 0)", Integer.class, id);
        if (used != null && used > 0) {
            throw new BusinessException(400, "该食品已被膳食日历使用，请先在膳食日历中移除后再删除");
        }
        int affected = jdbc.update("DELETE FROM food WHERE id = ?", id);
        if (affected == 0) {
            throw new BusinessException(404, "食品不存在");
        }
    }

    public List<Map<String, Object>> meals(String weekDay, Integer mealType) {
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT m.id, m.week_day AS weekDay, m.food_id AS foodId, f.food_name AS foodName, f.food_type AS foodType, f.price, f.is_halal AS isHalal, " +
                        "m.meal_type AS mealType, m.taste FROM meal m LEFT JOIN food f ON f.id = m.food_id " +
                        "WHERE (m.is_deleted IS NULL OR m.is_deleted = 0) ");
        if (StringUtils.hasText(weekDay)) {
            sql.append(" AND m.week_day = ? ");
            args.add(weekDay.trim());
        }
        if (mealType != null) {
            sql.append(" AND m.meal_type = ? ");
            args.add(mealType);
        }
        sql.append(" ORDER BY FIELD(m.week_day,'周一','周二','周三','周四','周五','周六','周日'), m.meal_type, m.id");
        return RowUtil.normalize(jdbc.queryForList(sql.toString(), args.toArray()));
    }

    public Map<String, Object> saveMeal(Map<String, Object> body) {
        Integer id = toInt(body.get("id"));
        String weekDay = text(body.get("weekDay"));
        Integer foodId = toInt(body.get("foodId"));
        Integer mealType = toInt(body.get("mealType"));
        String taste = text(body.get("taste"));
        if (!List.of("周一", "周二", "周三", "周四", "周五", "周六", "周日").contains(weekDay)) {
            throw new BusinessException(400, "请选择正确的星期");
        }
        if (mealType == null || mealType < 1 || mealType > 3) {
            throw new BusinessException(400, "请选择餐次（早餐/午餐/晚餐）");
        }
        if (foodId == null) {
            throw new BusinessException(400, "请选择食品");
        }
        Integer foodCount = jdbc.queryForObject("SELECT COUNT(*) FROM food WHERE id = ?", Integer.class, foodId);
        if (foodCount == null || foodCount == 0) {
            throw new BusinessException(404, "食品不存在");
        }
        if (id != null) {
            jdbc.update("UPDATE meal SET week_day=?, food_id=?, meal_type=?, taste=?, is_deleted=0 WHERE id=?", weekDay, foodId, mealType, taste, id);
        } else {
            jdbc.update("INSERT INTO meal(week_day, food_id, meal_type, taste, is_deleted) VALUES(?,?,?,?,0)", weekDay, foodId, mealType, taste);
            id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }
        final int savedId = id;
        return meals(null, null).stream().filter(m -> Integer.valueOf(savedId).equals(m.get("id"))).findFirst().orElse(null);
    }

    public void deleteMeal(Integer id) {
        int affected = jdbc.update("UPDATE meal SET is_deleted = 1 WHERE id = ?", id);
        if (affected == 0) {
            throw new BusinessException(404, "膳食记录不存在");
        }
    }

    private String text(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }

    private Integer toInt(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "参数格式不正确");
        }
    }
}
