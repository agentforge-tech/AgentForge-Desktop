package com.agentforge.backend.domain.vo;

/**
 * @description 下拉选项类
 * @author changlu
 * @date 2025/11/30
 */
public class Option<T> {
    private String key;
    private T value;
    private String label;
    private boolean disabled;
    
    // 构造函数
    public Option(String key, T value) {
        this.key = key;
        this.value = value;
        this.label = key; // 默认label与key相同
    }
    
    public Option(String key, T value, String label) {
        this(key, value);
        this.label = label;
    }
    
    // Getter和Setter方法
    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    
    public T getValue() { return value; }
    public void setValue(T value) { this.value = value; }
    
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean disabled) { this.disabled = disabled; }
}
