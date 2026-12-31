package dev.rendercore.engine.flywheel;

import io.github.douira.glsl_transformer.GLSLParser;
import io.github.douira.glsl_transformer.ast.data.ChildNodeList;
import io.github.douira.glsl_transformer.ast.node.TranslationUnit;
import io.github.douira.glsl_transformer.ast.node.Version;
import io.github.douira.glsl_transformer.ast.node.external_declaration.ExternalDeclaration;
import io.github.douira.glsl_transformer.ast.node.statement.CompoundStatement;
import io.github.douira.glsl_transformer.ast.transform.ASTBuilder;
import io.github.douira.glsl_transformer.ast.transform.ASTInjectionPoint;
import io.github.douira.glsl_transformer.ast.transform.JobParameters;
import io.github.douira.glsl_transformer.ast.transform.SingleASTTransformer;
import io.github.douira.glsl_transformer.ast.print.ASTPrinter;
import io.github.douira.glsl_transformer.ast.query.RootSupplier;
import io.github.douira.glsl_transformer.parser.ParseShape;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AST merger for the declaration and main-body portion of a preprocessed Flywheel
 * vertex template. This deliberately does not perform attribute adaptation,
 * shaderpack-specific light handling, or program compilation.
 */
public final class FlywheelVertexTemplateMerger {
    private static final Pattern VERSION = Pattern.compile(
            "(?m)^\\s*#version\\s+(\\d+)(?:\\s+\\w+)?[^\\r\\n]*(?:\\r?\\n|$)");
    private static final ParseShape<GLSLParser.CompoundStatementContext, CompoundStatement>
            COMPOUND_STATEMENT_SHAPE = new ParseShape<>(
            GLSLParser.CompoundStatementContext.class,
            GLSLParser::compoundStatement,
            ASTBuilder::visitCompoundStatement);

    private FlywheelVertexTemplateMerger() {
    }

    /**
     * Prepends Flywheel's global declarations and main-body statements to an Iris
     * vertex program. Both inputs must already have passed Iris/JCPP preprocessing.
     * The template must contain exactly one usable main definition; the Iris source
     * must already contain its own main definition.
     *
     * <p>Fail-closed: parse errors, missing versions, and missing main definitions
     * propagate to the caller. No partially merged source is returned.</p>
     */
    public static String mergeDeclarationsAndMainBody(String irisVertexSource,
                                                        String preprocessedFlywheelTemplate) {
        Objects.requireNonNull(irisVertexSource, "irisVertexSource");
        Objects.requireNonNull(preprocessedFlywheelTemplate, "preprocessedFlywheelTemplate");

        int irisVersion = parseVersion(irisVertexSource, "Iris vertex source");
        int flywheelVersion = parseVersion(preprocessedFlywheelTemplate, "Flywheel vertex template");

        SingleASTTransformer<JobParameters> targetTransformer = new SingleASTTransformer<>();
        targetTransformer.setRootSupplier(RootSupplier.PREFIX_UNORDERED_ED_EXACT);
        targetTransformer.getLexer().version = Version.fromNumber(irisVersion);

        SingleASTTransformer<JobParameters> templateTransformer = new SingleASTTransformer<>();
        templateTransformer.setRootSupplier(RootSupplier.PREFIX_UNORDERED_ED_EXACT);
        templateTransformer.getLexer().version = Version.fromNumber(flywheelVersion);

        targetTransformer.setTransformation((targetTree, targetRoot) -> {
            TranslationUnit templateTree =
                    templateTransformer.parseSeparateTranslationUnit(preprocessedFlywheelTemplate);
            var templateMainBody = templateTree.getOneMainDefinitionBody();
            ExternalDeclaration templateMain =
                    templateMainBody.getAncestor(ExternalDeclaration.class);

            var declarations = ChildNodeList.collect(
                    templateTree.getChildren().stream().filter(node -> node != templateMain),
                    templateTree);
            targetTree.injectNodes(ASTInjectionPoint.BEFORE_DECLARATIONS, declarations);

            String mainBodySource = ASTPrinter.printSimple(templateMainBody);
            CompoundStatement mergedBody = templateTransformer.parseNodeSeparate(
                    templateTransformer.getRootSupplier(),
                    COMPOUND_STATEMENT_SHAPE,
                    mainBodySource);
            targetTree.prependMainFunctionBody(mergedBody.getStatements());
        });

        return targetTransformer.transform(irisVertexSource);
    }

    private static int parseVersion(String source, String label) {
        Matcher matcher = VERSION.matcher(source);
        if (!matcher.find()) {
            throw new IllegalArgumentException(label + " must contain a #version directive");
        }
        int version = Integer.parseInt(matcher.group(1));
        if (version < 110 || version > 460) {
            throw new IllegalArgumentException(label + " has unsupported GLSL version " + version);
        }
        return version;
    }
}
