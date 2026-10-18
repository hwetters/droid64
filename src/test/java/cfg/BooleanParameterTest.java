package cfg;

import org.junit.Assert;
import org.junit.Test;

import droid64.cfg.BooleanParameter;

public class BooleanParameterTest {

	@Test
	public void test() {
		var par = new BooleanParameter("UnitTest.Boolean");
		par.parse("true");
		Assert.assertEquals("","UnitTest.Boolean=true", par.toString());
		par.parse(null);
		Assert.assertEquals("","UnitTest.Boolean=false", par.toString());
		par.parse("false");
		Assert.assertEquals("","UnitTest.Boolean=false", par.toString());
		par.parse("yes");
		Assert.assertEquals("","UnitTest.Boolean=true", par.toString());
		par.parse("no");
		Assert.assertEquals("","UnitTest.Boolean=false", par.toString());
		par.setValue(true);
		Assert.assertEquals("","UnitTest.Boolean=true", par.toString());
		par.setValue(false);
		Assert.assertEquals("","UnitTest.Boolean=false", par.toString());


		par.reset();
		par.hashCode();
		// The parameter first, so its equals() is called with null
		Assert.assertNotEquals("null test", par, null);
		// The same object, through another variable
		var same = par;
		Assert.assertEquals("self compare", same, par);
		Assert.assertEquals("bool1", new BooleanParameter("UnitTest.Boolean"), par);
		Assert.assertNotEquals("bool2", new BooleanParameter("UnitTest.Boolean2"), par);
		Assert.assertEquals("compare", 0, par.compareTo(new BooleanParameter("UnitTest.Boolean")));
		par.getType();
	}
}
