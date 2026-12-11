package org.zeith.hammeranims.core.client.model;

import com.google.common.base.MoreObjects;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;
import org.zeith.hammeranims.api.geometry.data.FaceUV;
import org.zeith.hammeranims.core.client.render.IVertexRenderer;
import org.zeith.hammeranims.core.client.render.vertex.*;
import org.zeith.hammeranims.core.utils.*;
import org.zeith.hammeranims.joml.*;

import java.lang.Math;
import java.util.*;

@Getter
public class ModelCubeF
{
	private static final TexturedQuadF[] EMPTY_QUAD_ARRAY = new TexturedQuadF[0];
	private final TexturedQuadF[] quads;
	public final VertexType vType;
	
	private ModelCubeF(TexturedQuadF[] quads, VertexType vType)
	{
		this.quads = quads;
		this.vType = vType;
	}
	
	public static ModelCubeF make(Vector3f origin, Vector3f size, CubeUVs uvResolver, float inflate, boolean mirror, int textureWidth, int textureHeight, VertexType vType)
	{
		float width = size.x();
		float height = size.y();
		float depth = size.z();
		
		float x1 = origin.x();
		float y1 = origin.y();
		float z1 = origin.z();
		
		List<TexturedQuadF> quads = new ArrayList<>(6);
		
		float x2 = x1 + Math.max(width, 0.008F);
		float y2 = y1 + Math.max(height, 0.008F);
		float z2 = z1 + Math.max(depth, 0.008F);
		
		x2 += inflate;
		y2 += inflate;
		z2 += inflate;
		x1 -= inflate;
		y1 -= inflate;
		z1 -= inflate;
		
		Vector3f v1 = new Vector3f(x1, y1, z1);
		Vector3f v2 = new Vector3f(x2, y1, z1);
		Vector3f v3 = new Vector3f(x2, y2, z1);
		Vector3f v4 = new Vector3f(x1, y2, z1);
		Vector3f v5 = new Vector3f(x1, y1, z2);
		Vector3f v6 = new Vector3f(x1, y2, z2);
		Vector3f v7 = new Vector3f(x2, y2, z2);
		Vector3f v8 = new Vector3f(x2, y1, z2);
		
		if(width != 0 && height != 0)
		{
			addQuad(quads, v3, v2, v1, v4, uvResolver, textureWidth, textureHeight, mirror, EnumFacing.NORTH);
			addQuad(quads, v6, v5, v8, v7, uvResolver, textureWidth, textureHeight, mirror, EnumFacing.SOUTH);
		}
		
		if(depth != 0 && height != 0)
		{
			addQuad(quads, v4, v1, v5, v6, uvResolver, textureWidth, textureHeight, mirror, mirror ? EnumFacing.EAST : EnumFacing.WEST);
			addQuad(quads, v7, v8, v2, v3, uvResolver, textureWidth, textureHeight, mirror, mirror ? EnumFacing.WEST : EnumFacing.EAST);
		}
		
		if(width != 0 && depth != 0)
		{
			addQuad(quads, v2, v8, v5, v1, uvResolver, textureWidth, textureHeight, mirror, EnumFacing.DOWN);
			addQuad(quads, v7, v3, v4, v6, uvResolver, textureWidth, textureHeight, mirror, EnumFacing.UP);
		}
		
		return new ModelCubeF(quads.toArray(EMPTY_QUAD_ARRAY), vType);
	}
	
	private static void addQuad(List<TexturedQuadF> quads, Vector3f pos1, Vector3f pos2, Vector3f pos3, Vector3f pos4, CubeUVs uvResolver, int textureWidth, int textureHeight, boolean mirror, EnumFacing direction)
	{
		TexturedQuadF q = makeQuad(pos1, pos2, pos3, pos4, uvResolver, textureWidth, textureHeight, mirror, direction);
		if(q != null) quads.add(q);
	}
	
	private static TexturedQuadF makeQuad(Vector3f pos1, Vector3f pos2, Vector3f pos3, Vector3f pos4, CubeUVs uvResolver, int textureWidth, int textureHeight, boolean mirror, EnumFacing direction)
	{
		CubeUVs.SizedUV uv = uvResolver.get(direction);
		if(uv == null) return null;
		
		float[] corners = new float[8];
		uv.getCorners(corners);
		
		if(mirror)
		{
			for(int i = 0; i < 2; i++)
			{
				float tmp = corners[i];
				corners[i] = corners[6 + i];
				corners[6 + i] = tmp;
				
				tmp = corners[2 + i];
				corners[2 + i] = corners[4 + i];
				corners[4 + i] = tmp;
			}
		}
		
		return new TexturedQuadF(
				new FaceUV(
						corners[0] / textureWidth,
						corners[4] / textureWidth,
						corners[1] / textureHeight,
						corners[5] / textureHeight,
						direction
				),
				new VertexF[] {
						makeVertex(pos1, corners[0] / textureWidth, corners[1] / textureHeight),
						makeVertex(pos2, corners[2] / textureWidth, corners[3] / textureHeight),
						makeVertex(pos3, corners[4] / textureWidth, corners[5] / textureHeight),
						makeVertex(pos4, corners[6] / textureWidth, corners[7] / textureHeight)
		}, mirror, direction);
	}
	
	private static VertexF makeVertex(Vector3f pos, float u, float v)
	{
		return new VertexF(pos, u, v);
	}
	
	public void render(IPoseEntry pose, IVertexRenderer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, @Nullable VertexType forceVType)
	{
		Matrix4f po = pose.getPose();
		Matrix3f no = pose.getNormal();
		
		for(TexturedQuadF quad : quads)
		{
			Vector3f normal = no.transform(quad.normal, new Vector3f());
			
			RenderVertex[] vts = quad.renderedVertices;
			VertexF[] vertices = quad.vertices;
			
			int l = vertices.length;
			for(int i = 0; i < l; i++)
			{
				VertexF vertex = vertices[i];
				float x = vertex.getPos().x() / 16.0F;
				float y = vertex.getPos().y() / 16.0F;
				float z = vertex.getPos().z() / 16.0F;
				Vector3f pos = new Vector3f(x, y, z);
				po.transformPosition(pos);
				
				vts[i] = new RenderVertex(
						pos.x, pos.y, pos.z,
						red, green, blue, alpha,
						vertex.getU(), vertex.getV(),
						packedOverlay, packedLight,
						normal.x, normal.y, normal.z
				);
			}
			
			vertexConsumer.vertex(MoreObjects.firstNonNull(forceVType, vType), vts);
		}
	}
}