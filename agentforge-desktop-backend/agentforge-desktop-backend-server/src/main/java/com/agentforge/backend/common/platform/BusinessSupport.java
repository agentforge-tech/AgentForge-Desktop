package com.agentforge.backend.common.platform;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapperImpl;
import com.agentforge.backend.domain.common.pager.PageQuery;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 仅提供转换/校验的小工具；各业务拥有自己的 service 与持久层。
 */
public final class BusinessSupport {

    private BusinessSupport() {}

    public static <T> T copy(Object source, Class<T> type) {
        try {
            T target = type.getDeclaredConstructor().newInstance();
            if (source != null) {
                BeanUtils.copyProperties(source, target);
            }
            return target;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static void copyNonNull(Object source, Object target) {
        BeanWrapperImpl bean = new BeanWrapperImpl(source);
        List<String> nulls = new ArrayList<String>();
        for (java.beans.PropertyDescriptor p : bean.getPropertyDescriptors()) {
            if (bean.getPropertyValue(p.getName()) == null) {
                nulls.add(p.getName());
            }
        }
        BeanUtils.copyProperties(source, target, nulls.toArray(new String[0]));
    }

    public static void required(Object value, String message) {
        if (value == null || (value instanceof String && ((String) value).trim().isEmpty())) {
            throw PlatformException.bad(message);
        }
    }

    public static void state(String value, String... allowed) {
        if (value != null && !new HashSet<String>(Arrays.asList(allowed)).contains(value)) {
            throw PlatformException.bad("状态或协议无效");
        }
    }

    public static void nonNegative(BigDecimal value) {
        if (value != null && value.signum() < 0) {
            throw PlatformException.bad("金额或倍率不可为负");
        }
    }

    public static <T> PageQuery<T> page(Integer current, Integer size, T model) {
        int p = current == null ? 1 : current;
        int s = size == null ? 20 : size;
        if (p < 1 || p > 100000 || s < 1 || s > 200) {
            throw PlatformException.bad("分页参数无效");
        }
        PageQuery<T> q = new PageQuery<T>(p, s);
        q.setModel(model);
        return q;
    }
}
