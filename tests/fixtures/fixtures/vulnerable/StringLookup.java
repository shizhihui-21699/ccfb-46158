package fixtures.vulnerable;

/** 夹具辅助类: 模拟从请求上下文按名字取值。 */
public class StringLookup {

    public String lookup(String name) {
        return name;
    }
}
