package com.luckycry.plugin;

import java.lang.reflect.Executable;
import java.util.HashMap;
import java.util.Map;

/** Reflection-friendly hook callback payload for plugin scripts. */
public final class PluginHookParam {
    public Object thisObject;
    public Object[] args;
    public Object result;
    public Throwable throwable;
    public final Object method;
    private boolean resultSet;
    private final Map<String, Object> extras = new HashMap<>();

    public PluginHookParam(Object thisObject, Object[] args, Executable method) {
        this.thisObject = thisObject;
        this.args = args == null ? new Object[0] : args;
        this.method = method;
    }

    public Object getMethod() { return method; }
    public Object getThisObject() { return thisObject; }
    public Object[] getArgs() { return args; }
    public Object getResult() { return result; }
    public void setResult(Object value) { this.result = value; this.resultSet = true; }
    public boolean isResultSet() { return resultSet; }
    public Throwable getThrowable() { return throwable; }
    public void setThrowable(Throwable value) { this.throwable = value; }
    public boolean hasThrowable() { return throwable != null; }
    public Object getObjectExtra(String key) { return key == null ? null : extras.get(key); }
    public void setObjectExtra(String key, Object value) {
        if (key == null) return;
        if (value == null) extras.remove(key); else extras.put(key, value);
    }
}
