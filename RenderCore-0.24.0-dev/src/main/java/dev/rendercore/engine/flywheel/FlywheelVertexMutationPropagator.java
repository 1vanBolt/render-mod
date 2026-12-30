package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.node.abstract_node.ASTNode;
import io.github.douira.glsl_transformer.ast.node.expression.Expression;
import io.github.douira.glsl_transformer.ast.node.expression.binary.AssignmentExpression;
import io.github.douira.glsl_transformer.ast.node.expression.unary.MemberAccessExpression;
import io.github.douira.glsl_transformer.ast.node.expression.ReferenceExpression;
import io.github.douira.glsl_transformer.ast.node.statement.CompoundStatement;
import io.github.douira.glsl_transformer.ast.node.statement.terminal.ExpressionStatement;
import io.github.douira.glsl_transformer.ast.print.ASTPrinter;
import io.github.douira.glsl_transformer.ast.query.Root;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.ast.traversal.ASTBaseVisitor;
import io.github.douira.glsl_transformer.ast.transform.JobParameters;
import io.github.douira.glsl_transformer.ast.transform.SingleASTTransformer;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mirrors Flywheel helper mutations of v.normal and v.texCoords into Iris'
 * extended tangent and mid-UV vertex attributes.
 *
 * <p>Input must be Iris/JCPP-preprocessed Flywheel vertex-template source.</p>
 */
public final class FlywheelVertexMutationPropagator {
    private static final Pattern VERSION = Pattern.compile(
            "(?m)^\\s*#version\\s+(\\d+)(?:\\s+\\w+)?[^\\r\\n]*(?:\\r?\\n|$)");

    private FlywheelVertexMutationPropagator() {
    }

    /**
     * Adds matching mutations to the extended tangent and mid-UV attributes.
     *
     * <p>When a Flywheel helper transforms `v.normal` or `v.texCoords` using
     * the previous value, the same operation must be applied to the Iris
     * extended attributes or shaderpack tangent-space data becomes stale.</p>
     */
    public static String propagate(String preprocessedFlywheelSource) {
        Objects.requireNonNull(preprocessedFlywheelSource, "preprocessedFlywheelSource");
        Matcher matcher = VERSION.matcher(preprocessedFlywheelSource);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Flywheel source must contain a #version directive");
        }
        int version = Integer.parseInt(matcher.group(1));

        SingleASTTransformer<JobParameters> transformer = new SingleASTTransformer<>();
        transformer.setRootSupplier(RootSupplier.PREFIX_UNORDERED_ED_EXACT);
        transformer.getLexer().version = Version.fromNumber(version);
        transformer.setTransformation((tree, root) -> root.indexBuildSession(() -> {
            mirrorAssignments(root, transformer, "normal", "_flw_at_tangent.xyz");
            mirrorAssignments(root, transformer, "texCoords", "_flw_mc_midTexCoord.xy");
        }));
        return transformer.transform(preprocessedFlywheelSource);
    }

    private static void mirrorAssignments(Root root,
                                          SingleASTTransformer<JobParameters> transformer,
                                          String memberName,
                                          String replacementTarget) {
        root.process(root.nodeIndex.getStream(ExpressionStatement.class),
                statement -> {
                    if (!new ReassignMatcherVisitor("v", memberName).startVisit(statement)) {
                        return;
                    }

                    String statementSource = ASTPrinter.printSimple(statement);
                    Pattern memberPattern = Pattern.compile(
                            "\\bv\\." + Pattern.quote(memberName) + "\\b");
                    String mirroredAssignment = memberPattern.matcher(statementSource)
                            .replaceAll(Matcher.quoteReplacement(replacementTarget));
                    CompoundStatement compound = statement.getAncestor(CompoundStatement.class);
                    if (compound == null) {
                        throw new IllegalStateException("Flywheel mutation statement has no compound parent");
                    }
                    int index = compound.getStatements().indexOf(statement);
                    if (index < 0) {
                        throw new IllegalStateException("Flywheel mutation statement is detached");
                    }
                    compound.getStatements().add(index + 1,
                            transformer.parseStatement(root, mirroredAssignment));
                });
    }

    private static final class ReassignMatcherVisitor extends ASTBaseVisitor<Boolean> {
        private final String targetName;
        private final String targetMember;
        private boolean inspectRightHandSide;

        private ReassignMatcherVisitor(String targetName, String targetMember) {
            this.targetName = targetName;
            this.targetMember = targetMember;
        }

        private boolean isTargetMemberAccess(ASTNode node) {
            if (!(node instanceof MemberAccessExpression memberAccess)) {
                return false;
            }
            return memberAccess.getMember().getName().equals(targetMember)
                    && memberAccess.getOperand() instanceof ReferenceExpression reference
                    && reference.getIdentifier().getName().equals(targetName);
        }

        @Override
        public Boolean startVisit(ASTNode node) {
            inspectRightHandSide = false;
            return super.startVisit(node);
        }

        @Override
        public Boolean visitRaw(ASTNode node) {
            if (node instanceof AssignmentExpression assignment) {
                if (isTargetMemberAccess(assignment.getLeft())) {
                    inspectRightHandSide = true;
                    Expression right = assignment.getRight();
                    return right.accept(this);
                }
            } else if (inspectRightHandSide && isTargetMemberAccess(node)) {
                return true;
            }
            return node.accept(this);
        }

        @Override
        public Boolean defaultResult() {
            return false;
        }

        @Override
        public Boolean aggregateResult(Boolean aggregate, Boolean nextResult) {
            return aggregate || nextResult;
        }
    }
}
