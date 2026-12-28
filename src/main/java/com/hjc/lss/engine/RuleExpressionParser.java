package com.hjc.lss.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 规则表达式解析器（递归下降法）。
 *
 * <p>文法：
 * <pre>
 *   expr       := orExpr
 *   orExpr     := andExpr ( '||' andExpr )*
 *   andExpr    := unary ( '&&' unary )*
 *   unary      := '!' unary | primary
 *   primary    := '(' expr ')' | comparison
 *   comparison := operand ('>' | '>=' | '<' | '<=' | '==' | '!=') operand
 *   operand    := number | identifier
 * </pre>
 *
 * <p>解析失败抛出带位置的中文错误信息，供规则配置页面直接提示，
 * 例如“第 9 个字符附近缺少比较运算符”。</p>
 */
public final class RuleExpressionParser {

    private final List<Token> tokens;
    private int pos;

    private RuleExpressionParser(List<Token> tokens) {
        this.tokens = tokens;
    }

    /** 解析表达式字符串，返回可求值的 AST */
    public static ExprNode parse(String expression) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("表达式不能为空");
        }
        List<Token> tokens = tokenize(expression);
        RuleExpressionParser parser = new RuleExpressionParser(tokens);
        ExprNode node = parser.parseOr();
        if (parser.peek().kind != Kind.EOF) {
            throw new IllegalArgumentException("表达式末尾存在多余内容：" + parser.peek().text);
        }
        return node;
    }

    // ------------------------------------------------------------------ 语法分析

    private ExprNode parseOr() {
        ExprNode left = parseAnd();
        while (peek().kind == Kind.OR) {
            next();
            left = new ExprNode.Or(left, parseAnd());
        }
        return left;
    }

    private ExprNode parseAnd() {
        ExprNode left = parseUnary();
        while (peek().kind == Kind.AND) {
            next();
            left = new ExprNode.And(left, parseUnary());
        }
        return left;
    }

    private ExprNode parseUnary() {
        if (peek().kind == Kind.NOT) {
            next();
            return new ExprNode.Not(parseUnary());
        }
        return parsePrimary();
    }

    private ExprNode parsePrimary() {
        Token token = peek();
        if (token.kind == Kind.LPAREN) {
            next();
            ExprNode inner = parseOr();
            expect(Kind.RPAREN, "缺少右括号");
            return inner;
        }
        return parseComparison();
    }

    private ExprNode parseComparison() {
        Operand left = parseOperand();
        Token opToken = peek();
        if (opToken.kind != Kind.OP) {
            throw new IllegalArgumentException("第 " + opToken.position + " 个字符附近缺少比较运算符（>, >=, <, <=, ==, !=）");
        }
        next();
        Operand right = parseOperand();

        // 归一化：常量放右边，便于求值
        if (left.isNumber && !right.isNumber) {
            return new ExprNode.Compare(right.name, flip(opToken.text), left.number);
        }
        if (!left.isNumber && right.isNumber) {
            return new ExprNode.Compare(left.name, opToken.text, right.number);
        }
        throw new IllegalArgumentException("比较运算两侧必须一侧为变量、另一侧为数值");
    }

    private Operand parseOperand() {
        Token token = peek();
        if (token.kind == Kind.NUM) {
            next();
            return Operand.number(token.number);
        }
        if (token.kind == Kind.IDENT) {
            next();
            return Operand.variable(token.text);
        }
        throw new IllegalArgumentException("第 " + token.position + " 个字符附近应为变量或数值，实际为：" + token.text);
    }

    /** 反转比较方向：60 < temp 等价于 temp > 60 */
    private String flip(String op) {
        return switch (op) {
            case ">" -> "<";
            case ">=" -> "<=";
            case "<" -> ">";
            case "<=" -> ">=";
            default -> op;
        };
    }

    // ------------------------------------------------------------------ 词法分析

    private static List<Token> tokenize(String expr) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        while (i < expr.length()) {
            char c = expr.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (Character.isDigit(c) || c == '.') {
                int start = i;
                while (i < expr.length() && (Character.isDigit(expr.charAt(i)) || expr.charAt(i) == '.')) {
                    i++;
                }
                String text = expr.substring(start, i);
                try {
                    tokens.add(new Token(Kind.NUM, text, Double.parseDouble(text), start));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("第 " + start + " 个字符附近数值格式错误：" + text);
                }
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < expr.length()
                        && (Character.isLetterOrDigit(expr.charAt(i)) || expr.charAt(i) == '_')) {
                    i++;
                }
                tokens.add(new Token(Kind.IDENT, expr.substring(start, i), 0, start));
                continue;
            }
            if (c == '&' || c == '|') {
                if (i + 1 < expr.length() && expr.charAt(i + 1) == c) {
                    tokens.add(new Token(c == '&' ? Kind.AND : Kind.OR, String.valueOf(c) + c, 0, i));
                    i += 2;
                    continue;
                }
                throw new IllegalArgumentException("第 " + i + " 个字符附近逻辑运算符必须成对出现（&& 或 ||）");
            }
            if (c == '!') {
                if (i + 1 < expr.length() && expr.charAt(i + 1) == '=') {
                    tokens.add(new Token(Kind.OP, "!=", 0, i));
                    i += 2;
                } else {
                    tokens.add(new Token(Kind.NOT, "!", 0, i));
                    i++;
                }
                continue;
            }
            if (c == '>' || c == '<') {
                String op = String.valueOf(c);
                if (i + 1 < expr.length() && expr.charAt(i + 1) == '=') {
                    op = op + "=";
                    i++;
                }
                tokens.add(new Token(Kind.OP, op, 0, i - op.length() + 1));
                i++;
                continue;
            }
            if (c == '=' && i + 1 < expr.length() && expr.charAt(i + 1) == '=') {
                tokens.add(new Token(Kind.OP, "==", 0, i));
                i += 2;
                continue;
            }
            if (c == '(') {
                tokens.add(new Token(Kind.LPAREN, "(", 0, i));
                i++;
                continue;
            }
            if (c == ')') {
                tokens.add(new Token(Kind.RPAREN, ")", 0, i));
                i++;
                continue;
            }
            throw new IllegalArgumentException("第 " + i + " 个字符附近存在无法识别的符号：" + c);
        }
        tokens.add(new Token(Kind.EOF, "<结束>", 0, expr.length()));
        return tokens;
    }

    // ------------------------------------------------------------------ 游标辅助

    private Token peek() {
        return tokens.get(pos);
    }

    private Token next() {
        return tokens.get(pos++);
    }

    private void expect(Kind kind, String message) {
        if (peek().kind != kind) {
            throw new IllegalArgumentException(message + "（第 " + peek().position + " 个字符附近）");
        }
        next();
    }

    private enum Kind { NUM, IDENT, OP, LPAREN, RPAREN, AND, OR, NOT, EOF }

    private record Token(Kind kind, String text, double number, int position) {
    }

    /** 比较运算的操作数：要么是变量名，要么是数值 */
    private record Operand(String name, double number, boolean isNumber) {
        static Operand number(double value) {
            return new Operand(null, value, true);
        }

        static Operand variable(String name) {
            return new Operand(name, 0, false);
        }
    }
}
